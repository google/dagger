/*
 * Copyright (C) 2026 The Dagger Authors.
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
import static com.squareup.javapoet.MethodSpec.constructorBuilder;
import static com.squareup.javapoet.MethodSpec.methodBuilder;
import static dagger.internal.codegen.extension.DaggerStreams.toImmutableList;
import static dagger.internal.codegen.extension.DaggerStreams.toImmutableSet;
import static dagger.internal.codegen.xprocessing.Accessibility.isElementAccessibleFrom;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.makeParametersCodeBlock;
import static javax.lang.model.element.Modifier.PRIVATE;

import androidx.room3.compiler.codegen.XCodeBlock;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.codegen.XTypeSpec;
import androidx.room3.compiler.processing.XConstructorElement;
import androidx.room3.compiler.processing.XExecutableParameterElement;
import androidx.room3.compiler.processing.XProcessingEnv;
import androidx.room3.compiler.processing.XType;
import androidx.room3.compiler.processing.XTypeElement;
import com.google.common.collect.ImmutableSet;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;
import java.util.Optional;
import javax.lang.model.element.Modifier;

/**
 * Generates stripped-down versions of {@link XTypeSpec} and {@link JavaFile} containing only the
 * declarations necessary for Bazel to create a correct header (ABI) jar.
 */
// TODO(b/414394222): Handle KotlinPoet implementation (once header-compilation is supported).
public final class HjarGenerator {
  public static JavaFile strip(JavaFile javaFile, XProcessingEnv processingEnv) {
    return JavaFile.builder(
            javaFile.packageName,
            toJavaPoet(skeletonType(javaFile.packageName, javaFile.typeSpec, processingEnv)))
        .skipJavaLangImports(javaFile.skipJavaLangImports)
        .build();
  }

  public static XTypeSpec strip(
      String packageName, XTypeSpec completeType, XProcessingEnv processingEnv) {
    return skeletonType(packageName, toJavaPoet(completeType), processingEnv);
  }

  /**
   * Returns a comma-separated {@link XCodeBlock} of Java default-value arguments to pass to an
   * accessible constructor of {@code superTypeElement} from {@code packageName}, or empty if no
   * explicit {@code super(...)} call is required (for example, when there is an accessible
   * zero-argument constructor).
   */
  public static Optional<XCodeBlock> getRequiredSuperConstructorArgs(
      String packageName, XTypeElement superTypeElement) {
    ImmutableSet<XConstructorElement> accessibleConstructors =
        superTypeElement.getConstructors().stream()
            .filter(
                constructor ->
                    // isElementAccessibleFrom doesn't take protected into account so check manually
                    constructor.isProtected() || isElementAccessibleFrom(constructor, packageName))
            .collect(toImmutableSet());

    // If there's an accessible default constructor we don't need to call super() manually.
    if (accessibleConstructors.isEmpty()
        || accessibleConstructors.stream()
            .anyMatch(constructor -> constructor.getParameters().isEmpty())) {
      return Optional.empty();
    }

    return Optional.of(
        makeParametersCodeBlock(
            // We just choose the first constructor (it doesn't really matter since we're
            // just trying to ensure the constructor body compiles).
            accessibleConstructors.stream().findFirst().get().getParameters().stream()
                .map(XExecutableParameterElement::getType)
                .map(XType::asTypeName)
                .map(HjarGenerator::getDefaultValueCodeBlock)
                .map(Optional::get)
                .collect(toImmutableList())));
  }

  /**
   * Returns an {@link XCodeBlock} containing the Java default value for the given {@code typeName},
   * or empty if {@code typeName} is {@link XTypeName#UNIT_VOID}.
   *
   * <p>See https://docs.oracle.com/javase/tutorial/java/nutsandbolts/datatypes.html.
   */
  public static Optional<XCodeBlock> getDefaultValueCodeBlock(XTypeName typeName) {
    return getDefaultValueCodeBlock(toJavaPoet(typeName));
  }

  private static Optional<XCodeBlock> getDefaultValueCodeBlock(TypeName typeName) {
    TypeName unannotatedType = typeName.withoutAnnotations();
    if (unannotatedType.equals(toJavaPoet(XTypeName.UNIT_VOID))) {
      return Optional.empty();
    }
    if (unannotatedType.isPrimitive()) {
      if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_BOOLEAN))) {
        return Optional.of(XCodeBlock.of("false"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_CHAR))) {
        return Optional.of(XCodeBlock.of("'\\u0000'"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_BYTE))) {
        return Optional.of(XCodeBlock.of("0"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_SHORT))) {
        return Optional.of(XCodeBlock.of("0"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_INT))) {
        return Optional.of(XCodeBlock.of("0"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_LONG))) {
        return Optional.of(XCodeBlock.of("0L"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_FLOAT))) {
        return Optional.of(XCodeBlock.of("0.0f"));
      } else if (unannotatedType.equals(toJavaPoet(XTypeName.PRIMITIVE_DOUBLE))) {
        return Optional.of(XCodeBlock.of("0.0d"));
      } else {
        throw new AssertionError("Unexpected type: " + typeName);
      }
    }
    return Optional.of(XCodeBlock.of("null"));
  }

  private static XTypeSpec skeletonType(
      String packageName, TypeSpec completeType, XProcessingEnv processingEnv) {
    boolean isOpen = !completeType.modifiers.contains(Modifier.FINAL);
    XTypeSpec.Builder skeleton = XTypeSpec.Companion.classBuilder(completeType.name, isOpen);
    toJavaPoet(skeleton)
        .addSuperinterfaces(completeType.superinterfaces)
        .addTypeVariables(completeType.typeVariables)
        .addModifiers(completeType.modifiers.toArray(new Modifier[0]))
        .addAnnotations(completeType.annotations);

    if (!completeType.superclass.equals(ClassName.OBJECT)) {
      toJavaPoet(skeleton).superclass(completeType.superclass);
    }

    completeType.methodSpecs.stream()
        .filter(method -> !method.modifiers.contains(PRIVATE) || method.isConstructor())
        .map(
            completeMethod ->
                skeletonMethod(packageName, completeType, completeMethod, processingEnv))
        .forEach(method -> toJavaPoet(skeleton).addMethod(method));

    completeType.fieldSpecs.stream()
        .filter(field -> !field.modifiers.contains(PRIVATE))
        .map(HjarGenerator::skeletonField)
        .forEach(field -> toJavaPoet(skeleton).addField(field));

    completeType.typeSpecs.stream()
        .map(type -> skeletonType(packageName, type, processingEnv))
        .forEach(skeleton::addType);

    completeType.alwaysQualifiedNames.forEach(names -> toJavaPoet(skeleton).alwaysQualify(names));

    completeType.originatingElements.forEach(toJavaPoet(skeleton)::addOriginatingElement);

    return skeleton.build();
  }

  private static MethodSpec skeletonMethod(
      String packageName,
      TypeSpec completeType,
      MethodSpec completeMethod,
      XProcessingEnv processingEnv) {
    MethodSpec.Builder skeleton =
        completeMethod.isConstructor()
            ? constructorBuilder()
            : methodBuilder(completeMethod.name).returns(completeMethod.returnType);

    if (completeMethod.isConstructor()) {
      getRequiredSuperCall(packageName, completeType, processingEnv)
          .ifPresent(superCall -> skeleton.addStatement("$L", superCall));
    } else if (!completeMethod.modifiers.contains(Modifier.ABSTRACT)) {
      getDefaultValueCodeBlock(completeMethod.returnType)
          .ifPresent(value -> skeleton.addStatement("return $L", toJavaPoet(value)));
    }

    return skeleton
        .addModifiers(completeMethod.modifiers)
        .addTypeVariables(completeMethod.typeVariables)
        .addParameters(completeMethod.parameters)
        .addExceptions(completeMethod.exceptions)
        .varargs(completeMethod.varargs)
        .addAnnotations(completeMethod.annotations)
        .build();
  }

  private static Optional<CodeBlock> getRequiredSuperCall(
      String packageName, TypeSpec completeType, XProcessingEnv processingEnv) {
    if (completeType.superclass.equals(toJavaPoet(XTypeName.ANY_OBJECT))) {
      return Optional.empty();
    }

    ClassName rawSuperClass = (ClassName) XTypeNames.rawJavaTypeName(completeType.superclass);
    XTypeElement superTypeElement = processingEnv.requireTypeElement(rawSuperClass.canonicalName());
    return getRequiredSuperConstructorArgs(packageName, superTypeElement)
        .map(args -> CodeBlock.of("super($L)", toJavaPoet(args)));
  }

  private static FieldSpec skeletonField(FieldSpec completeField) {
    FieldSpec.Builder skeleton =
        FieldSpec.builder(
                completeField.type,
                completeField.name,
                completeField.modifiers.toArray(new Modifier[0]))
            .addAnnotations(completeField.annotations);
    if (completeField.modifiers.contains(Modifier.FINAL)) {
      // Final fields must be initialized so use the default value.
      skeleton.initializer(toJavaPoet(getDefaultValueCodeBlock(completeField.type).get()));
    }
    return skeleton.build();
  }

  private HjarGenerator() {}
}
