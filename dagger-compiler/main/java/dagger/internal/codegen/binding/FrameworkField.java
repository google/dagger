/*
 * Copyright (C) 2014 The Dagger Authors.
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

package dagger.internal.codegen.binding;

import static androidx.room3.compiler.processing.XElementKt.isConstructor;
import static androidx.room3.compiler.processing.XElementKt.isMethod;
import static androidx.room3.compiler.processing.XElementKt.isMethodParameter;
import static androidx.room3.compiler.processing.XElementKt.isTypeElement;
import static com.google.common.collect.Iterables.getLast;
import static dagger.internal.codegen.model.BindingKind.MEMBERS_INJECTOR;
import static dagger.internal.codegen.xprocessing.Accessibility.isTypeAccessibleFromPublicApi;
import static dagger.internal.codegen.xprocessing.NullableTypeNames.asNullableTypeName;
import static dagger.internal.codegen.xprocessing.XElements.getSimpleName;

import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.processing.XElement;
import androidx.room3.compiler.processing.XType;
import com.google.common.base.CaseFormat;
import dagger.internal.codegen.base.MapType;
import dagger.internal.codegen.compileroption.CompilerOptions;
import dagger.internal.codegen.xprocessing.Nullability;
import java.util.Optional;

/**
 * A value object that represents a field in the generated Component class.
 *
 * <p>Examples:
 *
 * <ul>
 *   <li>{@code Provider<String>}
 *   <li>{@code Producer<Widget>}
 *   <li>{@code Provider<Map<SomeMapKey, MapValue>>}.
 * </ul>
 */
public final class FrameworkField {

  /**
   * Returns {@code true} if a component framework field for {@code type} must use a wildcard type
   * argument (e.g. {@code Provider<?>}) rather than {@code type}.
   *
   * <p>In Kotlin codegen, component framework fields use {@code Provider<T>}/{@code Producer<T>}
   * only for public non-parameterized types and {@code Provider<?>}/{@code Producer<?>} otherwise.
   * In Java codegen, this always returns {@code false}.
   */
  public static boolean useWildcardType(XType type) {
    return !isTypeAccessibleFromPublicApi(type);
  }

  /**
   * Returns the type argument to use when instantiating a generic framework type (such as {@code
   * DelegateFactory}, {@code DelegateProducer}, or {@code SwitchingProviderImpl}) for {@code
   * binding}.
   *
   * <p>When the component framework field uses a wildcard or raw type (for example, {@code
   * Provider<*>} or {@code Producer<*>} in Kotlin), returns nullable {@link XTypeName#ANY_OBJECT}
   * ({@code Any?} in Kotlin) so that Kotlin constructor calls do not depend on inferring a type
   * argument from a star projection. Otherwise returns the binding's framework field type argument.
   */
  public static XTypeName typeArgument(
      ContributionBinding binding, CompilerOptions compilerOptions) {
    Optional<XType> type = bindingType(binding);
    if (type.isEmpty() || useWildcardType(binding.contributedType())) {
      return XTypeName.ANY_OBJECT.copy(/* nullable= */ true);
    }
    return asNullableTypeName(type.get().asTypeName(), binding.nullability(), compilerOptions);
  }

  /**
   * Creates a framework field.
   *
   * @param fieldName the base name of the field. The name of the raw type of the field will be
   *     added as a suffix
   * @param frameworkClassName the framework class that wraps the type (e.g., {@code Provider}).
   * @param type the base type of the field (e.g., {@code Foo}).
   */
  public static FrameworkField create(
      String fieldName,
      XClassName frameworkClassName,
      XType type,
      CompilerOptions compilerOptions) {
    return create(
        fieldName,
        frameworkClassName,
        Optional.of(type),
        compilerOptions);
  }

  /**
   * Returns a {@link FrameworkField} with the given {@code fieldName}, {@code frameworkClassName},
   * {@code type}.
   *
   * <p>If the {@code type} isn't present, the field type will be the raw {@code frameworkClassName}
   * type.
   */
  public static FrameworkField create(
      String fieldName,
      XClassName frameworkClassName,
      Optional<XType> type,
      CompilerOptions compilerOptions) {
    return createInternal(
        fieldName, frameworkClassName, type, Nullability.NOT_NULLABLE, compilerOptions);
  }

  /**
   * A framework field for a {@link ContributionBinding}.
   *
   * @param frameworkClassName if present, the field will use this framework class instead of the
   *     normal one for the binding's type.
   */
  public static FrameworkField forBinding(
      ContributionBinding binding,
      Optional<XClassName> frameworkClassName,
      CompilerOptions compilerOptions) {
    return createInternal(
        bindingName(binding),
        frameworkClassName.orElse(binding.frameworkType().frameworkClassName()),
        bindingType(binding),
        binding.nullability(),
        compilerOptions);
  }

  private static String bindingName(ContributionBinding binding) {
    if (binding.bindingElement().isPresent()) {
      String name = bindingElementName(binding.bindingElement().get());
      return binding.kind().equals(MEMBERS_INJECTOR) ? name + "MembersInjector" : name;
    }
    return KeyVariableNamer.name(binding.key());
  }

  private static Optional<XType> bindingType(ContributionBinding binding) {
    if (binding.contributionType().isMultibinding()) {
      return Optional.of(binding.contributedType());
    }

    // If the binding key type is a Map<K, Provider<V>>, we need to change field type to a raw
    // type. This is because it actually needs to be changed to Map<K, dagger.internal.Provider<V>>,
    // but that gets into assignment issues when the field is passed to methods that expect
    // Map<K, javax.inject.Provider<V>>. We could add casts everywhere, but it is easier to just
    // make the field itself a raw type.
    if (MapType.isMapOfProvider(binding.contributedType())) {
      return Optional.empty();
    }

    return Optional.of(binding.key().type().xprocessing());
  }

  private static FrameworkField createInternal(
      String fieldName,
      XClassName frameworkClassName,
      Optional<XType> type,
      Nullability nullability,
      CompilerOptions compilerOptions) {
    return new FrameworkField(
        frameworkFieldName(fieldName, frameworkClassName),
        frameworkFieldType(frameworkClassName, type, nullability, compilerOptions));
  }

  private static XTypeName frameworkFieldType(
      XClassName frameworkClassName,
      Optional<XType> type,
      Nullability nullability,
      CompilerOptions compilerOptions) {
    if (type.isEmpty()) {
      return frameworkClassName;
    }
    return frameworkClassName.parametrizedBy(
        asNullableTypeName(type.get().asTypeName(), nullability, compilerOptions));
  }

  private static String frameworkFieldName(String fieldName, XClassName frameworkClassName) {
    String suffix = getLast(frameworkClassName.getSimpleNames());
    return fieldName.endsWith(suffix) ? fieldName : fieldName + suffix;
  }

  private static String bindingElementName(XElement bindingElement) {
    if (isConstructor(bindingElement)) {
      return bindingElementName(bindingElement.getEnclosingElement());
    } else if (isMethod(bindingElement)) {
      return getSimpleName(bindingElement);
    } else if (isTypeElement(bindingElement)) {
      return CaseFormat.UPPER_CAMEL.to(CaseFormat.LOWER_CAMEL, getSimpleName(bindingElement));
    } else if (isMethodParameter(bindingElement)) {
      return getSimpleName(bindingElement);
    } else {
      throw new IllegalArgumentException("Unexpected binding " + bindingElement);
    }
  }

  private final String name;
  private final XTypeName type;

  FrameworkField(String name, XTypeName type) {
    this.name = name;
    this.type = type;
  }

  public String name() {
    return name;
  }

  public XTypeName type() {
    return type;
  }
}
