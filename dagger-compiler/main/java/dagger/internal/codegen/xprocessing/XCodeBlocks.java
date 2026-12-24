/*
 * Copyright (C) 2025 The Dagger Authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dagger.internal.codegen.xprocessing;

import static androidx.room3.compiler.codegen.compat.XConverters.toJavaPoet;
import static androidx.room3.compiler.codegen.compat.XConverters.toKotlinPoet;
import static com.google.common.base.Preconditions.checkArgument;
import static com.google.common.base.Preconditions.checkNotNull;
import static com.google.common.base.Preconditions.checkState;
import static com.google.common.collect.Streams.stream;
import static dagger.internal.codegen.xprocessing.XTypeNames.daggerProviderOf;
import static javax.lang.model.element.Modifier.PUBLIC;

import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XCodeBlock;
import androidx.room3.compiler.codegen.XParameterSpec;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.codegen.compat.XConverters;
import androidx.room3.compiler.processing.XType;
import androidx.room3.compiler.processing.XTypeArgument;
import androidx.room3.compiler.processing.XTypeElement;
import com.google.common.base.Splitter;
import com.google.errorprone.annotations.CanIgnoreReturnValue;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collector;

/** Convenience methods for creating {@link XCodeBlock}s. */
public final class XCodeBlocks {
  /**
   * Returns an {@link XCodeBlock} with the given java implementation and an empty kotlin
   * implementation.
   *
   * <p>This is a temporary stop gap to allow us to migrate from javapoet to xprocessing without
   * having to do a strict top-down approach.
   */
  public static XCodeBlock toXPoet(CodeBlock codeBlock) {
    return XConverters.toXPoet(codeBlock, com.squareup.kotlinpoet.CodeBlock.of(""));
  }

  /**
   * Joins {@link XCodeBlock} instances in a manner suitable for use as method parameters (or
   * arguments).
   */
  public static Collector<XCodeBlock, ?, XCodeBlock> toParametersCodeBlock() {
    // TODO(ronshapiro,jakew): consider adding zero-width spaces to help line breaking when the
    // formatter is off. If not, inline this
    return joining(", ");
  }

  /**
   * Concatenates {@link XCodeBlock} instances so that each non-empty block ends with a newline,
   * avoiding duplicate newlines for blocks that already end with one (such as those created by
   * {@link #ofStatement}).
   */
  public static Collector<XCodeBlock, ?, XCodeBlock> toConcatenatedCodeBlock() {
    return Collector.of(
        XCodeBlock::builder,
        (builder, codeBlock) -> {
          CodeBlock javaBlock = toJavaPoet(codeBlock);
          if (!javaBlock.isEmpty()) {
            toJavaPoet(builder).add(javaBlock);
            if (!javaBlock.toString().endsWith("\n")) {
              toJavaPoet(builder).add("\n");
            }
          }
          com.squareup.kotlinpoet.CodeBlock kotlinBlock = toKotlinPoet(codeBlock);
          if (!kotlinBlock.isEmpty()) {
            toKotlinPoet(builder).add(kotlinBlock);
            if (!kotlinBlock.toString().endsWith("\n")) {
              toKotlinPoet(builder).add("\n");
            }
          }
        },
        (left, right) -> {
          toJavaPoet(left).add(toJavaPoet(right).build());
          toKotlinPoet(left).add(toKotlinPoet(right).build());
          return left;
        },
        builder -> {
          // Preserve the blank line previously emitted by joining("\n", "", "\n") for empty inputs.
          if (toJavaPoet(builder).isEmpty()) {
            toJavaPoet(builder).add("\n");
          }
          if (toKotlinPoet(builder).isEmpty()) {
            toKotlinPoet(builder).add("\n");
          }
          return builder.build();
        });
  }

  /** Returns a comma-separated version of {@code codeBlocks} as one unified {@link XCodeBlock}. */
  public static XCodeBlock makeParametersCodeBlock(Iterable<XCodeBlock> codeBlocks) {
    return stream(codeBlocks).collect(toParametersCodeBlock());
  }

  /**
   * Returns a comma-separated {@link XCodeBlock} using the name of every parameter in {@code
   * parameters}.
   */
  public static XCodeBlock parameterNames(Iterable<XParameterSpec> parameters) {
    // TODO(ronshapiro): Add DaggerStreams.stream(Iterable)
    return stream(parameters)
        .map(p -> XCodeBlock.of("%N", p.getName())) // SUPPRESS_GET_NAME_CHECK
        .collect(toParametersCodeBlock());
  }

  /**
   * Returns one unified {@link XCodeBlock} concatenating each item in {@code codeBlocks} so that
   * each non-empty block ends with a newline.
   */
  public static XCodeBlock concat(Iterable<XCodeBlock> codeBlocks) {
    return stream(codeBlocks).collect(toConcatenatedCodeBlock());
  }

  /**
   * Returns an anonymous {@link javax.inject.Provider} class with the single {@link
   * javax.inject.Provider#get()} method that returns the given {@code expression}.
   */
  public static XCodeBlock anonymousProvider(XExpression expression) {
    return anonymousProvider(
        expression.type().asTypeName(), ofStatement("return %L", expression.codeBlock()));
  }

  /**
   * Returns an anonymous {@link javax.inject.Provider} class with the single {@link
   * javax.inject.Provider#get()} method implemented by {@code body}.
   */
  public static XCodeBlock anonymousProvider(XTypeName providedType, XCodeBlock body) {
    return XCodeBlock.of(
        "%L",
        XTypeSpecs.anonymousClassBuilder()
            .addSuperinterface(daggerProviderOf(providedType))
            .addFunction(
                XFunSpecs.methodBuilder("get")
                    .isOverride(true)
                    .addModifiers(PUBLIC)
                    .returns(providedType)
                    .addCode(body)
                    .build())
            .build());
  }

  /** Returns an {@link XCodeBlock} containing a single statement. */
  public static XCodeBlock ofStatement(String format, Object... args) {
    return XCodeBlock.builder().addStatement(format, args).build();
  }

  /**
   * Returns an {@link XCodeBlock} that instantiates a generic type with inferred type arguments in
   * Java ({@code new Foo<>()}) and explicit type arguments in Kotlin ({@code Foo<Bar>()}).
   *
   * <p>Use this instead of {@link XCodeBlock#ofNewInstance} when Java should emit the diamond
   * operator (for example, to preserve existing Java output or support raw/wildcard target fields)
   * while Kotlin needs explicit type arguments (for example, when assigning to {@code Provider<*>}).
   */
  public static XCodeBlock ofNewInstanceWithInferredJavaTypeArguments(XTypeName typeName) {
    return ofNewInstanceWithInferredJavaTypeArguments(typeName, "");
  }

  /**
   * Returns an {@link XCodeBlock} that instantiates a generic type with inferred type arguments in
   * Java ({@code new Foo<>(...)}) and explicit type arguments in Kotlin ({@code Foo<Bar>(...)}).
   *
   * <p>Use this instead of {@link XCodeBlock#ofNewInstance} when Java should emit the diamond
   * operator (for example, to preserve existing Java output or support raw/wildcard target fields)
   * while Kotlin needs explicit type arguments (for example, when assigning to {@code Provider<*>}).
   */
  public static XCodeBlock ofNewInstanceWithInferredJavaTypeArguments(
      XTypeName typeName, String argsFormatString, Object... args) {
    XTypeName nonNullTypeName = typeName.copy(/* nullable= */ false);
    TypeName javaTypeName = toJavaPoet(nonNullTypeName);
    checkArgument(
        javaTypeName instanceof ParameterizedTypeName,
        "Expected a parameterized type name, but got %s",
        typeName);
    com.squareup.kotlinpoet.TypeName kotlinTypeName = toKotlinPoet(nonNullTypeName);
    if (kotlinTypeName instanceof com.squareup.kotlinpoet.ParameterizedTypeName) {
      checkArgument(
          ((com.squareup.kotlinpoet.ParameterizedTypeName) kotlinTypeName)
              .getTypeArguments().stream()
                  .noneMatch(arg -> arg instanceof com.squareup.kotlinpoet.WildcardTypeName),
          "Kotlin constructor calls cannot have wildcard/projected type arguments: %s",
          typeName);
    }
    XCodeBlock.Builder builder = XCodeBlock.builder();
    XCodeBlock argsCodeBlock = XCodeBlock.of(argsFormatString, args);
    toJavaPoet(builder)
        .add(
            "new $T<>($L)",
            ((ParameterizedTypeName) javaTypeName).rawType.withoutAnnotations(),
            toJavaPoet(argsCodeBlock));
    toKotlinPoet(builder).add("%T(%L)", kotlinTypeName, toKotlinPoet(argsCodeBlock));
    return builder.build();
  }

  /**
   * Returns an {@link XCodeBlock} that casts {@code expression} to {@code typeName} without extra
   * parentheses around {@code expression} in Java ({@code (T) expr} in Java, {@code (expr) as T} in
   * Kotlin).
   *
   * <p>Prefer {@link XCodeBlock#ofCast(XTypeName, XCodeBlock)} when extra parentheses are
   * acceptable.
   */
  public static XCodeBlock ofUnparenthesizedCast(XTypeName typeName, XCodeBlock expression) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("($T) $L", toJavaPoet(typeName), toJavaPoet(expression));
    toKotlinPoet(builder).add("(%L) as %T", toKotlinPoet(expression), toKotlinPoet(typeName));
    return builder.build();
  }

  /**
   * Returns a {@link SwitchBuilder} for a dual-language {@code switch} (Java) / {@code when}
   * (Kotlin) block.
   */
  public static SwitchBuilder switchBuilder(String expressionFormat, Object... args) {
    return switchBuilder(XCodeBlock.of(expressionFormat, args));
  }

  /**
   * Returns a {@link SwitchBuilder} for a dual-language {@code switch} (Java) / {@code when}
   * (Kotlin) block.
   */
  public static SwitchBuilder switchBuilder(XCodeBlock expression) {
    return new SwitchBuilder(expression);
  }

  /** Returns {@code expression} cast to a type. */
  public static XCodeBlock cast(XCodeBlock expression, XClassName castTo) {
    return XCodeBlock.ofCast(castTo, expression);
  }

  public static XCodeBlock typeName(XType type) {
    return XCodeBlock.of("%T", type.asTypeName());
  }

  public static XCodeBlock typeName(XTypeArgument typeArgument) {
    return XCodeBlock.of("%T", typeArgument.asTypeName());
  }

  public static XCodeBlock staticReferenceOf(XTypeElement typeElement) {
    if (typeElement.isKotlinObject() && !typeElement.isCompanionObject()) {
      // Call through the singleton instance.
      // See: https://kotlinlang.org/docs/reference/java-to-kotlin-interop.html#static-methods
      XCodeBlock.Builder builder = XCodeBlock.builder();
      toJavaPoet(builder).add("$T.INSTANCE", toJavaPoet(typeElement.asClassName()));
      toKotlinPoet(builder).add("%T", toKotlinPoet(typeElement.asClassName()));
      return builder.build();
    }
    return XCodeBlock.of("%T", typeElement.asClassName());
  }

  public static XCodeBlock stringLiteral(String toWrap) {
    return XCodeBlock.of("%S", toWrap);
  }

  public static XCodeBlock join(Iterable<XCodeBlock> codeBlocks, String separator) {
    return stream(codeBlocks).collect(joining(separator));
  }

  public static Collector<XCodeBlock, ?, XCodeBlock> joining(String separator) {
    return Collector.of(
        () -> new XCodeBlockJoiner(separator, XCodeBlock.builder()),
        XCodeBlockJoiner::add,
        XCodeBlockJoiner::merge,
        XCodeBlockJoiner::join);
  }

  public static Collector<XCodeBlock, ?, XCodeBlock> joining(
      String separator, String prefix, String suffix) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    if (prefix != null && !prefix.isEmpty()) {
      builder.add("%L", prefix);
    }
    return Collector.of(
        () -> new XCodeBlockJoiner(separator, builder),
        XCodeBlockJoiner::add,
        XCodeBlockJoiner::merge,
        joiner -> {
          if (suffix != null && !suffix.isEmpty()) {
            builder.add("%L", suffix);
          }
          return joiner.join();
        });
  }

  public static boolean isEmpty(XCodeBlock codeBlock) {
    // TODO(bcorso): Take into account kotlin code blocks.
    return toJavaPoet(codeBlock).isEmpty();
  }

  public static XCodeBlock ofJavaClassLiteral(XTypeName typeName) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("$T.class", toJavaPoet(typeName).withoutAnnotations());
    toKotlinPoet(builder).add("%T::class.java", toKotlinPoet(typeName));
    return builder.build();
  }

  /** Returns a language-specific code block for a newly created array. */
  public static XCodeBlock ofNewArray(XTypeName componentTypeName, XCodeBlock values) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("new $T[] {$L}", toJavaPoet(componentTypeName), toJavaPoet(values));
    toKotlinPoet(builder)
        .add("%L(%L)", kotlinArrayFactory(componentTypeName), toKotlinPoet(values));
    return builder.build();
  }

  private static String kotlinArrayFactory(XTypeName componentTypeName) {
    if (componentTypeName.equals(XTypeName.PRIMITIVE_BOOLEAN)) {
      return "booleanArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_BYTE)) {
      return "byteArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_CHAR)) {
      return "charArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_DOUBLE)) {
      return "doubleArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_FLOAT)) {
      return "floatArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_INT)) {
      return "intArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_LONG)) {
      return "longArrayOf";
    } else if (componentTypeName.equals(XTypeName.PRIMITIVE_SHORT)) {
      return "shortArrayOf";
    } else {
      return "arrayOf";
    }
  }

  /** Returns a language-specific code block for a byte constant. */
  public static XCodeBlock ofByte(byte byteValue) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("(byte) $L", byteValue);
    toKotlinPoet(builder).add(byteValue < 0 ? "(%L).toByte()" : "%L.toByte()", byteValue);
    return builder.build();
  }

  /** Returns a language-specific code block for a double constant. */
  public static XCodeBlock ofDouble(double doubleValue) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("$LD", doubleValue);
    toKotlinPoet(builder).add("%L", doubleValue);
    return builder.build();
  }

  /** Returns a language-specific code block for a short constant. */
  public static XCodeBlock ofShort(short shortValue) {
    XCodeBlock.Builder builder = XCodeBlock.builder();
    toJavaPoet(builder).add("(short) $L", shortValue);
    toKotlinPoet(builder).add(shortValue < 0 ? "(%L).toShort()" : "%L.toShort()", shortValue);
    return builder.build();
  }

  public static XCodeBlock ofLocalVal(
      String name, XTypeName typeName, String format, Object... args) {
    return ofLocalVal(name, typeName, XCodeBlock.of(format, args));
  }

  public static XCodeBlock ofLocalVal(String name, XTypeName typeName, XCodeBlock initialization) {
    return XCodeBlock.builder()
        .addLocalVariable(name, typeName, /* isMutable= */ false, initialization)
        .build();
  }

  public static XCodeBlock ofLocalVar(
      String name, XTypeName typeName, String format, Object... args) {
    return ofLocalVar(name, typeName, XCodeBlock.of(format, args));
  }

  public static XCodeBlock ofLocalVar(String name, XTypeName typeName, XCodeBlock initialization) {
    return XCodeBlock.builder()
        .addLocalVariable(name, typeName, /* isMutable= */ true, initialization)
        .build();
  }

  private static final class XCodeBlockJoiner {
    private final String delimiter;
    private final XCodeBlock.Builder builder;
    private boolean first = true;

    XCodeBlockJoiner(String delimiter, XCodeBlock.Builder builder) {
      this.delimiter = delimiter;
      this.builder = builder;
    }

    @CanIgnoreReturnValue
    XCodeBlockJoiner add(XCodeBlock codeBlock) {
      if (!first) {
        if (!toKotlinPoet(codeBlock).isEmpty()) {
          toKotlinPoet(builder).add(delimiter);
        }
        if (!toJavaPoet(codeBlock).isEmpty()) {
          toJavaPoet(builder).add(delimiter);
        }
      }
      first = false;

      if (!toKotlinPoet(codeBlock).isEmpty()) {
        toKotlinPoet(builder).add(toKotlinPoet(codeBlock));
      }
      if (!toJavaPoet(codeBlock).isEmpty()) {
        toJavaPoet(builder).add(toJavaPoet(codeBlock));
      }
      return this;
    }

    @CanIgnoreReturnValue
    XCodeBlockJoiner merge(XCodeBlockJoiner other) {
      add(other.builder.build());
      return this;
    }

    XCodeBlock join() {
      return builder.build();
    }
  }

  /**
   * Builds a dual-language {@code switch} (Java) / {@code when} (Kotlin) {@link XCodeBlock}.
   *
   * <p>Each case statement should be an unterminated statement (e.g., {@code
   * XCodeBlock.of("return ...")}, not {@link #ofStatement}) that terminates control flow (e.g.,
   * {@code return} or {@code throw}), because {@code SwitchBuilder} wraps it with {@code
   * addStatement} and Java {@code switch} branches do not emit {@code break;} (whereas Kotlin
   * {@code when} branches never fall through).
   */
  public static final class SwitchBuilder {
    private static final Splitter LINE_SPLITTER = Splitter.on(Pattern.compile("\\r?\\n"));

    private final XCodeBlock expression;
    private final List<SwitchCase> cases = new ArrayList<>();
    private XCodeBlock defaultStatement;

    private SwitchBuilder(XCodeBlock expression) {
      this.expression = checkNotNull(expression);
    }

    /**
     * Adds a case branch whose body is a single inline unterminated statement (e.g., {@code
     * XCodeBlock.of("return ...")}, not {@link #ofStatement}). The statement must terminate control
     * flow (e.g., {@code return} or {@code throw}) since no {@code break;} is emitted in Java.
     */
    @CanIgnoreReturnValue
    public SwitchBuilder addCase(XCodeBlock label, XCodeBlock statement) {
      cases.add(new SwitchCase(checkNotNull(label), checkNotNull(statement), Optional.empty()));
      return this;
    }

    /**
     * Adds a case branch with a comment and single unterminated statement body (e.g., {@code
     * XCodeBlock.of("return ...")}, not {@link #ofStatement}) separated by a trailing blank line
     * for readability. The statement must terminate control flow (e.g., {@code return} or {@code
     * throw}) since no {@code break;} is emitted in Java.
     */
    @CanIgnoreReturnValue
    public SwitchBuilder addCase(XCodeBlock label, String comment, XCodeBlock statement) {
      cases.add(
          new SwitchCase(checkNotNull(label), checkNotNull(statement), Optional.of(comment)));
      return this;
    }

    /**
     * Sets the {@code default} (Java) / {@code else} (Kotlin) branch using an unterminated
     * statement (e.g., {@code XCodeBlock.of("throw ...")}, not {@link #ofStatement}).
     */
    @CanIgnoreReturnValue
    public SwitchBuilder addDefault(XCodeBlock statement) {
      checkState(defaultStatement == null, "Default branch already added.");
      this.defaultStatement = checkNotNull(statement);
      return this;
    }

    public XCodeBlock build() {
      XCodeBlock.Builder builder = XCodeBlock.builder();
      toJavaPoet(builder).beginControlFlow("switch ($L)", toJavaPoet(expression));
      toKotlinPoet(builder).beginControlFlow("when (%L)", toKotlinPoet(expression));
      for (SwitchCase switchCase : cases) {
        if (switchCase.comment.isPresent()) {
          List<String> commentLines = LINE_SPLITTER.splitToList(switchCase.comment.get());
          toJavaPoet(builder)
              .add("case $L: // $L\n", toJavaPoet(switchCase.label), commentLines.get(0));
          for (int i = 1; i < commentLines.size(); i++) {
            toJavaPoet(builder).add("// $L\n", commentLines.get(i));
          }
          toJavaPoet(builder)
              .addStatement("$L", toJavaPoet(switchCase.statement))
              .add("\n");
          for (String commentLine : commentLines) {
            toKotlinPoet(builder).add("// %L\n", commentLine);
          }
        } else {
          toJavaPoet(builder)
              .addStatement(
                  "case $L: $L", toJavaPoet(switchCase.label), toJavaPoet(switchCase.statement));
        }
        toKotlinPoet(builder)
            .addStatement(
                "%L -> %L", toKotlinPoet(switchCase.label), toKotlinPoet(switchCase.statement));
        if (switchCase.comment.isPresent()) {
          toKotlinPoet(builder).add("\n");
        }
      }
      if (defaultStatement != null) {
        toJavaPoet(builder).addStatement("default: $L", toJavaPoet(defaultStatement));
        toKotlinPoet(builder).addStatement("else -> %L", toKotlinPoet(defaultStatement));
      }
      toJavaPoet(builder).endControlFlow();
      toKotlinPoet(builder).endControlFlow();
      return builder.build();
    }

    private static final class SwitchCase {
      final XCodeBlock label;
      final XCodeBlock statement;
      final Optional<String> comment;

      SwitchCase(XCodeBlock label, XCodeBlock statement, Optional<String> comment) {
        this.label = label;
        this.statement = statement;
        this.comment = comment;
      }
    }
  }

  private XCodeBlocks() {}
}
