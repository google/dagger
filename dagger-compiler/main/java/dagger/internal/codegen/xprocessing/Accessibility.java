/*
 * Copyright (C) 2015 The Dagger Authors.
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

import static androidx.room3.compiler.processing.XElementKt.isField;
import static androidx.room3.compiler.processing.XElementKt.isTypeElement;
import static androidx.room3.compiler.processing.XTypeKt.isArray;
import static androidx.room3.compiler.processing.compat.XConverters.getProcessingEnv;
import static dagger.internal.codegen.xprocessing.NullableTypeNames.asNullableTypeName;
import static dagger.internal.codegen.xprocessing.XElements.asTypeElement;
import static dagger.internal.codegen.xprocessing.XElements.isExecutable;
import static dagger.internal.codegen.xprocessing.XElements.isPackage;
import static dagger.internal.codegen.xprocessing.XElements.isPrivate;
import static dagger.internal.codegen.xprocessing.XElements.isPublic;
import static dagger.internal.codegen.xprocessing.XTypeElements.isNested;
import static dagger.internal.codegen.xprocessing.XTypes.asArray;
import static dagger.internal.codegen.xprocessing.XTypes.getEnclosingType;
import static dagger.internal.codegen.xprocessing.XTypes.isDeclared;
import static dagger.internal.codegen.xprocessing.XTypes.isNoType;
import static dagger.internal.codegen.xprocessing.XTypes.isNullType;
import static dagger.internal.codegen.xprocessing.XTypes.isPrimitive;
import static dagger.internal.codegen.xprocessing.XTypes.isTypeVariable;

import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.processing.XConstructorElement;
import androidx.room3.compiler.processing.XElement;
import androidx.room3.compiler.processing.XExecutableElement;
import androidx.room3.compiler.processing.XMemberContainer;
import androidx.room3.compiler.processing.XProcessingEnv;
import androidx.room3.compiler.processing.XType;
import androidx.room3.compiler.processing.XTypeArgument;
import androidx.room3.compiler.processing.XTypeElement;
import dagger.internal.codegen.compileroption.CompilerOptions;
import java.util.Optional;

/**
 * Utility methods for determining whether a {@link XType} or an {@link XElement} is accessible
 * given the rules outlined in <a
 * href="https://docs.oracle.com/javase/specs/jls/se8/html/jls-6.html#jls-6.6">section 6.6 of the
 * Java Language Specification</a>.
 *
 * <p>This class only provides an approximation for accessibility. It does not always yield the same
 * result as the compiler, but will always err on the side of declaring something inaccessible. This
 * ensures that using this class will never result in generating code that will not compile.
 */
public final class Accessibility {
  /**
   * Returns a publicly accessible {@link XExpressionType} for the given {@code type}.
   *
   * <p>When generating Kotlin, returns {@code type} if it is accessible from a public API, or
   * {@link Object} otherwise.
   */
  public static XExpressionType publicApiType(XType type) {
    // TODO: b/432473752 - Return the raw type (e.g. `Foo` / `Foo<*>`) instead of `Object` when
    // the raw type is publicly accessible.
    return isTypeAccessibleFromPublicApi(type)
        ? XExpressionType.create(type)
        : XExpressionType.create(
            getProcessingEnv(type).requireType(XTypeName.ANY_OBJECT).makeNullable());
  }

  /**
   * Returns a publicly accessible {@link XTypeName} for the given {@code type}, falling back to
   * nullable {@code Any?} when {@code type} is not publicly accessible in Kotlin codegen.
   */
  public static XTypeName publicApiTypeName(XType type) {
    return publicApiType(type).asTypeName();
  }

  /**
   * Returns a publicly accessible {@link XTypeName} for the given {@code type} and {@code
   * nullability}, falling back to nullable {@code Any?} when {@code type} is not publicly
   * accessible in Kotlin codegen.
   */
  public static XTypeName publicApiTypeName(
      XType type, Nullability nullability, CompilerOptions compilerOptions) {
    return asNullableTypeName(publicApiTypeName(type), nullability, compilerOptions);
  }

  /**
   * Returns {@code true} if the given type can be referenced from the public API of a method.
   *
   * <p>When generating Java, this method always returns {@code true}, since any type can be
   * referenced from the public API of a method that has access to it.
   *
   * <p>When generating Kotlin, this method only returns {@code true} for public non-parameterized
   * types.
   */
  public static boolean isTypeAccessibleFromPublicApi(XType type) {
    // In Java, any type can be referenced from the public API of a method.
    return true;
  }

  /** Returns true if the given type can be referenced from any package. */
  public static boolean isTypePubliclyAccessible(XType type, CompilerOptions compilerOptions) {
    return isTypeAccessibleFrom(type, Optional.empty(), compilerOptions);
  }

  /** Returns true if the given type can be referenced from any package. */
  public static boolean isTypePubliclyAccessible(XTypeArgument typeArgument) {
    return isTypeAccessibleFrom(typeArgument, Optional.empty());
  }

  /** Returns true if the given type can be referenced from any package. */
  public static boolean isTypePubliclyAccessible(XType type) {
    return isTypeAccessibleFrom(type, Optional.empty());
  }

  /** Returns true if the given type argument can be referenced from code in the given package. */
  public static boolean isTypeAccessibleFrom(XTypeArgument typeArgument, String packageName) {
    return isTypeAccessibleFrom(typeArgument, Optional.of(packageName));
  }

  /** Returns true if the given type can be referenced from code in the given package. */
  public static boolean isTypeAccessibleFrom(
      XType type, String packageName, CompilerOptions compilerOptions) {
    return isTypeAccessibleFrom(type, Optional.of(packageName), compilerOptions);
  }

  /** Returns true if the given type can be referenced from code in the given package. */
  public static boolean isTypeAccessibleFrom(XType type, String packageName) {
    return isTypeAccessibleFrom(type, Optional.of(packageName));
  }

  private static boolean isTypeAccessibleFrom(
      XType type, Optional<String> packageName, CompilerOptions compilerOptions) {
    return isTypeAccessibleFrom(type, packageName);
  }

  private static boolean isTypeAccessibleFrom(
      XTypeArgument typeArgument, Optional<String> packageName) {
    // The accessibility of a type argument is the same as the accessibility of the type itself.
    return isTypeAccessibleFrom(typeArgument.getType(), packageName);
  }

  private static boolean isTypeAccessibleFrom(XType type, Optional<String> packageName) {
    if (isNoType(type) || isPrimitive(type) || isNullType(type) || isTypeVariable(type)) {
      return true;
    } else if (isArray(type)) {
      return isTypeAccessibleFrom(asArray(type).getComponentType(), packageName);
    } else if (isDeclared(type)) {
      XType enclosingType = getEnclosingType(type);
      if (enclosingType != null && !isTypeAccessibleFrom(enclosingType, packageName)) {
        return false;
      }
      if (!isElementAccessibleFrom(type.getTypeElement(), packageName)) {
        return false;
      }
      return type.getTypeArguments().stream()
          .allMatch(typeArgument -> isTypeAccessibleFrom(typeArgument, packageName));
    }
    throw new AssertionError(String.format("%s should not be checked for accessibility", type));
  }

  /** Returns true if the given element can be referenced from any package. */
  public static boolean isElementPubliclyAccessible(XElement element) {
    return isElementAccessibleFrom(element, Optional.empty());
  }

  /** Returns true if the given element can be referenced from code in the given package. */
  // TODO(gak): account for protected
  // TODO(bcorso): account for kotlin srcs (package-private doesn't exist, internal does exist).
  public static boolean isElementAccessibleFrom(XElement element, String packageName) {
    return isElementAccessibleFrom(element, Optional.of(packageName));
  }

  private static boolean isElementAccessibleFrom(XElement element, Optional<String> packageName) {
    if (isPackage(element)) {
      return true;
    } else if (isTypeElement(element)) {
      return isNested(asTypeElement(element))
          ? accessibleMember(element, packageName)
          : accessibleModifiers(element, packageName);
    } else if (isExecutable(element) || isField(element)) {
      return accessibleMember(element, packageName);
    }
    throw new AssertionError();
  }

  private static boolean accessibleMember(XElement element, Optional<String> packageName) {
    return isElementAccessibleFrom(element.getEnclosingElement(), packageName)
        && accessibleModifiers(element, packageName);
  }

  private static boolean accessibleModifiers(XElement element, Optional<String> packageName) {
    if (isPublic(element)) {
      return true;
    } else if (isPrivate(element)) {
      return false;
    }
    XMemberContainer container = element.getClosestMemberContainer();
    return packageName.isPresent()
        && container.isFromJava()
        && container.getClassName().packageName().contentEquals(packageName.get());
  }

  /**
   * Returns true if the given method or constructor on an accessible supertype can be overridden or
   * invoked from a subtype in {@code packageName}, or in any package if {@code packageName} is
   * empty.
   */
  public static boolean isExecutableAccessibleFromSubtype(
      XExecutableElement executable, Optional<String> packageName) {
    return executable.isProtected() || accessibleModifiers(executable, packageName);
  }

  /** Returns true if the raw type of {@code type} is accessible from the given package. */
  public static boolean isRawTypeAccessible(XType type, String requestingPackage) {
    return isDeclared(type)
        ? isElementAccessibleFrom(type.getTypeElement(), requestingPackage)
        : isTypeAccessibleFrom(type, requestingPackage);
  }

  /** Returns true if the raw type of {@code type} is accessible from any package. */
  public static boolean isRawTypePubliclyAccessible(XType type) {
    return isDeclared(type)
        ? isElementPubliclyAccessible(type.getTypeElement())
        : isTypePubliclyAccessible(type);
  }

  /**
   * Returns an accessible {@link XExpressionType} in {@code requestingPackage} based on {@code
   * type}:
   *
   * <ul>
   *   <li>When generating Kotlin, returns {@link #publicApiType(XType)} (which is publicly
   *       accessible from any package and matches Kotlin factory and members injector signatures).
   *   <li>When generating Java, returns {@code type} if it is accessible from the package, its raw
   *       type if the raw type is accessible from the package, or {@link Object} otherwise.
   * </ul>
   */
  public static XExpressionType accessibleExpressionType(XType type, String requestingPackage) {
    if (isTypeAccessibleFrom(type, requestingPackage)) {
      return XExpressionType.create(type);
    } else if (isDeclared(type) && isRawTypeAccessible(type, requestingPackage)) {
      return XExpressionType.createRawType(type);
    } else {
      return XExpressionType.create(getProcessingEnv(type).requireType(XTypeName.ANY_OBJECT));
    }
  }

  /**
   * Returns an accessible type name in {@code requestingClass}'s package based on {@code type}.
   *
   * @see #accessibleExpressionType(XType, String)
   */
  public static XTypeName accessibleTypeName(
      XType type, XClassName requestingClass, XProcessingEnv processingEnv) {
    return accessibleExpressionType(type, requestingClass.getPackageName()).asTypeName();
  }

  /**
   * Returns {@code true} if {@code typeElement} has a no-arg constructor that is not private and
   * is not an uncallable Kotlin {@code protected} constructor.
   */
  public static boolean hasVisibleDefaultConstructor(XTypeElement typeElement) {
    return visibleDefaultConstructor(typeElement).isPresent();
  }

  /**
   * Returns the no-arg constructor of {@code typeElement} if it is not private and is not an
   * uncallable Kotlin {@code protected} constructor.
   */
  public static Optional<XConstructorElement> visibleDefaultConstructor(XTypeElement typeElement) {
    return typeElement.getConstructors().stream()
        .filter(constructor -> constructor.getParameters().isEmpty())
        .filter(constructor -> !isPrivate(constructor))
        .findAny();
  }

  private Accessibility() {}
}
