/*
 * Copyright (C) 2016 The Dagger Authors.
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

package dagger.internal.codegen;

import static androidx.room3.compiler.codegen.compat.XConverters.toJavaPoet;
import static com.google.common.truth.Truth.assertThat;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.anonymousProvider;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.toConcatenatedCodeBlock;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.toParametersCodeBlock;
import static org.junit.Assert.assertThrows;

import androidx.room3.compiler.codegen.CodeLanguage;
import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XCodeBlock;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.codegen.compat.XConverters;
import dagger.internal.codegen.xprocessing.XCodeBlocks;
import dagger.internal.codegen.xprocessing.XTypeNames;
import java.util.Arrays;
import java.util.Collections;
import java.util.stream.Stream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/** Tests for {@link XCodeBlocks}. */
@RunWith(JUnit4.class)
public final class XCodeBlocksTest {
  private static final XCodeBlock objectO = XCodeBlock.of("%T o", Object.class);
  private static final XCodeBlock stringS = XCodeBlock.of("%T s", String.class);
  private static final XCodeBlock intI = XCodeBlock.of("%T i", int.class);

  @Test
  public void testToParametersCodeBlock() {
    assertThat(toJavaPoet(Stream.of(objectO, stringS, intI).collect(toParametersCodeBlock())))
        .isEqualTo(
            toJavaPoet(XCodeBlock.of("%T o, %T s, %T i", Object.class, String.class, int.class)));
  }

  @Test
  public void testToParametersCodeBlock_empty() {
    assertThat(
        toJavaPoet(Stream.<XCodeBlock>of().collect(toParametersCodeBlock())))
            .isEqualTo(toJavaPoet(XCodeBlock.of("")));
  }

  @Test
  public void testToParametersCodeBlock_oneElement() {
    assertThat(toJavaPoet(Stream.of(objectO).collect(toParametersCodeBlock())))
        .isEqualTo(toJavaPoet(objectO));
  }

  @Test
  public void testConcat_ofStatementBlocks() {
    XCodeBlock codeBlock =
        XCodeBlocks.concat(
            Arrays.asList(
                XCodeBlocks.ofStatement("this.%N = %L", "foo", "bar"),
                XCodeBlocks.ofStatement("this.%N = %L", "baz", "qux")));

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo("this.foo = bar;\nthis.baz = qux;\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo("this.foo = bar\nthis.baz = qux\n");
  }

  @Test
  public void testConcat_blocksWithoutTrailingNewlines() {
    XCodeBlock codeBlock =
        XCodeBlocks.concat(Arrays.asList(XCodeBlock.of("a();"), XCodeBlock.of("b();")));

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("a();\nb();\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN)).isEqualTo("a();\nb();\n");
  }

  @Test
  public void testConcat_mixedBlocksAndEmptyElements() {
    XCodeBlock codeBlock =
        Stream.of(
                XCodeBlock.of("a();"),
                XCodeBlock.of(""),
                XCodeBlocks.ofStatement("b()"),
                XCodeBlock.of("c();"))
            .parallel()
            .collect(toConcatenatedCodeBlock());

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("a();\nb();\nc();\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo("a();\nb()\nc();\n");
  }

  @Test
  public void testConcat_empty() {
    XCodeBlock codeBlock = XCodeBlocks.concat(Collections.emptyList());

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN)).isEqualTo("\n");
  }

  @Test
  public void testOfStatement() {
    XCodeBlock codeBlock = XCodeBlocks.ofStatement("this.%N = %L", "foo", "bar");

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("this.foo = bar;\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN)).isEqualTo("this.foo = bar\n");
  }

  @Test
  public void testOfNewInstanceWithInferredJavaTypeArguments_noArgs() {
    XClassName foo = XClassName.get("test", "Foo");
    XClassName bar = XClassName.get("test", "Bar");
    XCodeBlock codeBlock =
        XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(foo.parametrizedBy(bar));

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("new test.Foo<>()");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo("test.Foo<test.Bar>()");
  }

  @Test
  public void testOfNewInstanceWithInferredJavaTypeArguments_withArgs() {
    XClassName switchingProvider = XClassName.get("test", "SwitchingProviderImpl");
    XCodeBlock codeBlock =
        XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(
            switchingProvider.parametrizedBy(XTypeName.ANY_OBJECT), "%L, %L", "componentImpl", 0);

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo("new test.SwitchingProviderImpl<>(componentImpl, 0)");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo("test.SwitchingProviderImpl<kotlin.Any>(componentImpl, 0)");
  }

  @Test
  public void testOfUnparenthesizedCast() {
    XTypeName typeVariable = XTypeNames.getTypeVariableName("T");
    XCodeBlock expr = XCodeBlock.ofNewInstance(XClassName.get("test", "Foo"), "");
    XCodeBlock codeBlock = XCodeBlocks.ofUnparenthesizedCast(typeVariable, expr);

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("(T) new test.Foo()");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN)).isEqualTo("(test.Foo()) as T");
  }

  @Test
  public void testSwitchBuilder_inlineCases() {
    XCodeBlock codeBlock =
        XCodeBlocks.switchBuilder("id / %L", 100)
            .addCase(XCodeBlock.of("%L", 0), XCodeBlock.of("return get0(id)"))
            .addCase(XCodeBlock.of("%L", 1), XCodeBlock.of("return get1(id)"))
            .addDefault(
                XCodeBlock.of(
                    "throw %L", XCodeBlock.ofNewInstance(XTypeNames.ASSERTION_ERROR, "id")))
            .build();

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "switch (id / 100) {\n"
                + "  case 0: return get0(id);\n"
                + "  case 1: return get1(id);\n"
                + "  default: throw new java.lang.AssertionError(id);\n"
                + "}\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "when (id / 100) {\n"
                + "  0 -> return get0(id)\n"
                + "  1 -> return get1(id)\n"
                + "  else -> throw java.lang.AssertionError(id)\n"
                + "}\n");
  }

  @Test
  public void testSwitchBuilder_commentedCases() {
    XTypeName typeVariable = XTypeNames.getTypeVariableName("T");
    XCodeBlock codeBlock =
        XCodeBlocks.switchBuilder("id")
            .addCase(
                XCodeBlock.of("%L", 0),
                "test.Foo",
                XCodeBlock.of(
                    "return %L",
                    XCodeBlocks.ofUnparenthesizedCast(
                        typeVariable, XCodeBlock.ofNewInstance(XClassName.get("test", "Foo"), ""))))
            .addCase(
                XCodeBlock.of("%L", 1),
                "test.Bar",
                XCodeBlock.of(
                    "return %L",
                    XCodeBlocks.ofUnparenthesizedCast(
                        typeVariable, XCodeBlock.ofNewInstance(XClassName.get("test", "Bar"), ""))))
            .addDefault(
                XCodeBlock.of(
                    "throw %L", XCodeBlock.ofNewInstance(XTypeNames.ASSERTION_ERROR, "id")))
            .build();

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "switch (id) {\n"
                + "  case 0: // test.Foo\n"
                + "  return (T) new test.Foo();\n"
                + "\n"
                + "  case 1: // test.Bar\n"
                + "  return (T) new test.Bar();\n"
                + "\n"
                + "  default: throw new java.lang.AssertionError(id);\n"
                + "}\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "when (id) {\n"
                + "  // test.Foo\n"
                + "  0 -> return (test.Foo()) as T\n"
                + "\n"
                + "  // test.Bar\n"
                + "  1 -> return (test.Bar()) as T\n"
                + "\n"
                + "  else -> throw java.lang.AssertionError(id)\n"
                + "}\n");
  }

  @Test
  public void testSwitchBuilder_noDefault() {
    XCodeBlock codeBlock =
        XCodeBlocks.switchBuilder("id")
            .addCase(XCodeBlock.of("%L", 0), XCodeBlock.of("return 42"))
            .build();

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "switch (id) {\n"
                + "  case 0: return 42;\n"
                + "}\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "when (id) {\n"
                + "  0 -> return 42\n"
                + "}\n");
  }

  @Test
  public void testSwitchBuilder_multilineComment() {
    XCodeBlock codeBlock =
        XCodeBlocks.switchBuilder("id")
            .addCase(
                XCodeBlock.of("%L", 0),
                "@Named(\"foo\\n\"\n    + \"bar\") java.lang.String",
                XCodeBlock.of("return a"))
            .addCase(
                XCodeBlock.of("%L", 1),
                "line1\r\nline2\nline3",
                XCodeBlock.of("return b"))
            .addDefault(
                XCodeBlock.of(
                    "throw %L", XCodeBlock.ofNewInstance(XTypeNames.ASSERTION_ERROR, "id")))
            .build();

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "switch (id) {\n"
                + "  case 0: // @Named(\"foo\\n\"\n"
                + "  //     + \"bar\") java.lang.String\n"
                + "  return a;\n"
                + "\n"
                + "  case 1: // line1\n"
                + "  // line2\n"
                + "  // line3\n"
                + "  return b;\n"
                + "\n"
                + "  default: throw new java.lang.AssertionError(id);\n"
                + "}\n");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "when (id) {\n"
                + "  // @Named(\"foo\\n\"\n"
                + "  //     + \"bar\") java.lang.String\n"
                + "  0 -> return a\n"
                + "\n"
                + "  // line1\n"
                + "  // line2\n"
                + "  // line3\n"
                + "  1 -> return b\n"
                + "\n"
                + "  else -> throw java.lang.AssertionError(id)\n"
                + "}\n");
  }

  @Test
  public void testSwitchBuilder_rejectsDuplicateDefault() {
    XCodeBlocks.SwitchBuilder builder =
        XCodeBlocks.switchBuilder("id").addDefault(XCodeBlock.of("return 0"));
    XCodeBlock statement = XCodeBlock.of("return 1");
    assertThrows(IllegalStateException.class, () -> builder.addDefault(statement));
  }

  @Test
  public void testOfNewInstanceWithInferredJavaTypeArguments_nullableTypes() {
    XClassName foo = XClassName.get("test", "Foo");
    XTypeName nullableBar = XClassName.get("test", "Bar").copy(/* nullable= */ true);
    XTypeName nullableParameterizedFoo = foo.parametrizedBy(nullableBar).copy(/* nullable= */ true);
    XCodeBlock codeBlock =
        XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(
            nullableParameterizedFoo, "%L", "arg");

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA)).isEqualTo("new test.Foo<>(arg)");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo("test.Foo<test.Bar?>(arg)");
  }

  @Test
  public void testOfNewInstanceWithInferredJavaTypeArguments_rejectsNonParameterizedType() {
    XClassName foo = XClassName.get("test", "Foo");
    assertThrows(
        IllegalArgumentException.class,
        () -> XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(foo));
  }

  @Test
  public void testOfNewInstanceWithInferredJavaTypeArguments_rejectsWildcardTypeArgument() {
    XClassName foo = XClassName.get("test", "Foo");
    XTypeName wildcardFoo = foo.parametrizedBy(XTypeName.ANY_WILDCARD);
    assertThrows(
        IllegalArgumentException.class,
        () -> XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(wildcardFoo));
  }

  @Test
  public void testAnonymousProvider() {
    XClassName foo = XClassName.get("test", "Foo");
    XCodeBlock codeBlock = anonymousProvider(foo, XCodeBlocks.ofStatement("return %L", "foo"));

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "new dagger.internal.Provider<test.Foo>() {\n"
                + "  @java.lang.Override\n"
                + "  public test.Foo get() {\n"
                + "    return foo;\n"
                + "  }\n"
                + "}");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "object : dagger.`internal`.Provider<test.Foo> {\n"
                + "  public override fun `get`(): test.Foo = foo\n"
                + "}");
  }

  @Test
  public void testAnonymousProvider_multiStatementBody() {
    XClassName foo = XClassName.get("test", "Foo");
    XCodeBlock body =
        XCodeBlock.builder()
            .addLocalVariable("result", foo, /* isMutable= */ false, XCodeBlock.of("createFoo()"))
            .addStatement("return %N", "result")
            .build();
    XCodeBlock codeBlock = anonymousProvider(foo, body);

    assertThat(XConverters.toString(codeBlock, CodeLanguage.JAVA))
        .isEqualTo(
            ""
                + "new dagger.internal.Provider<test.Foo>() {\n"
                + "  @java.lang.Override\n"
                + "  public test.Foo get() {\n"
                + "    final test.Foo result = createFoo();\n"
                + "    return result;\n"
                + "  }\n"
                + "}");
    assertThat(XConverters.toString(codeBlock, CodeLanguage.KOTLIN))
        .isEqualTo(
            ""
                + "object : dagger.`internal`.Provider<test.Foo> {\n"
                + "  public override fun `get`(): test.Foo {\n"
                + "    val result: test.Foo = createFoo()\n"
                + "    return result\n"
                + "  }\n"
                + "}");
  }
}
