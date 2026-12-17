/*
 * Copyright (C) 2024 The Dagger Authors.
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

import static com.google.common.collect.Iterables.getOnlyElement;
import static dagger.internal.codegen.binding.SourceFiles.generatedMonitoringModuleName;
import static dagger.internal.codegen.extension.DaggerStreams.toImmutableSet;
import static dagger.internal.codegen.xprocessing.XTypeNames.LAZY;
import static dagger.internal.codegen.xprocessing.XTypeNames.providerTypeNames;
import static dagger.internal.codegen.xprocessing.XTypes.isDeclared;
import static dagger.internal.codegen.xprocessing.XTypes.isEffectivelyWildcard;
import static dagger.internal.codegen.xprocessing.XTypes.isRawParameterizedType;
import static dagger.internal.codegen.xprocessing.XTypes.unwrapType;

import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.processing.XProcessingEnv;
import androidx.room3.compiler.processing.XType;
import androidx.room3.compiler.processing.XTypeArgument;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.ImmutableSetMultimap;
import com.google.common.collect.Multimaps;
import dagger.internal.codegen.base.DaggerSuperficialValidation;
import dagger.internal.codegen.base.FrameworkTypes;
import dagger.internal.codegen.base.MapType;
import dagger.internal.codegen.base.SetType;
import dagger.internal.codegen.model.DaggerType;
import dagger.internal.codegen.model.Key;
import dagger.internal.codegen.xprocessing.XTypeNames;
import java.util.Optional;
import javax.inject.Inject;

/** Stores the bindings and declarations of a component by key. */
final class ComponentDeclarations {
  private final XProcessingEnv processingEnv;
  private final KeyFactory keyFactory;
  private final ImmutableSetMultimap<Key, ContributionBinding> bindings;
  private final ImmutableSetMultimap<Key, DelegateDeclaration> delegates;
  private final ImmutableSetMultimap<Key, OptionalBindingDeclaration> optionalBindings;
  private final ImmutableSetMultimap<Key, SubcomponentDeclaration> subcomponents;
  private final ImmutableSetMultimap<Key, MultibindingDeclaration> multibindings;
  private final ImmutableSetMultimap<Key, ContributionBinding> multibindingContributions;
  private final ImmutableSetMultimap<Key, DelegateDeclaration> delegateMultibindingContributions;

  private ComponentDeclarations(
      XProcessingEnv processingEnv,
      KeyFactory keyFactory,
      ImmutableSetMultimap<Key, ContributionBinding> bindings,
      ImmutableSetMultimap<Key, DelegateDeclaration> delegates,
      ImmutableSetMultimap<Key, OptionalBindingDeclaration> optionalBindings,
      ImmutableSetMultimap<Key, SubcomponentDeclaration> subcomponents,
      ImmutableSetMultimap<Key, MultibindingDeclaration> multibindings,
      ImmutableSetMultimap<Key, ContributionBinding> multibindingContributions,
      ImmutableSetMultimap<Key, DelegateDeclaration> delegateMultibindingContributions) {
    this.processingEnv = processingEnv;
    this.keyFactory = keyFactory;
    this.bindings = bindings;
    this.delegates = delegates;
    this.optionalBindings = optionalBindings;
    this.subcomponents = subcomponents;
    this.multibindings = multibindings;
    this.multibindingContributions = multibindingContributions;
    this.delegateMultibindingContributions = delegateMultibindingContributions;
  }

  ImmutableSet<ContributionBinding> bindings(Key key) {
    return bindings.get(key);
  }

  ImmutableSet<DelegateDeclaration> delegates(Key key) {
    // @Binds @IntoMap declarations have key Map<K, V> but may be requested as
    // Map<K, Provider/Producer<V>> keys, so unwrap the multibinding map contribution key first.
    // TODO(b/366277730): This can be simplified to "delegates.get(key)" once the flag for
    // "useFrameworkTypeInMapMultibindingContributionKey" is removed.
    return delegates.get(
        key.multibindingContributionIdentifier().isPresent()
            ? keyFactory.unwrapMapValueType(key)
            : key);
  }

  /**
   * Returns the delegate multibinding contributions (e.g. {@code @Binds @IntoMap}) for the given
   * {@code key}, or an empty set if none exist.
   *
   * <p>For map multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Map<K, V>}
   *   <li> {@code Map<K, Provider<V>>}
   *   <li> {@code Map<K, Producer<V>>}
   *   <li> {@code Map<K, Produced<V>>}
   * </ul>
   *
   * <p>For set multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Set<V>}
   *   <li> {@code Set<Produced<V>>}
   * </ul>
   */
  ImmutableSet<DelegateDeclaration> delegateMultibindingContributions(Key key) {
    return delegateMultibindingContributions.get(unwrapMultibindingKey(key, processingEnv));
  }

  /**
   * Returns the multibinding declarations (i.e. {@code @Multibinds}) for the given {@code key}, or
   * an empty set if none exists.
   *
   * <p>For map multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Map<K, V>}
   *   <li> {@code Map<K, Provider<V>>}
   *   <li> {@code Map<K, Producer<V>>}
   *   <li> {@code Map<K, Produced<V>>}
   * </ul>
   *
   * <p>For set multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Set<V>}
   *   <li> {@code Set<Produced<V>>}
   * </ul>
   */
  ImmutableSet<MultibindingDeclaration> multibindings(Key key) {
    return multibindings.get(unwrapMultibindingKey(key, processingEnv));
  }

  /**
   * Returns the multibinding contributions (e.g. {@code @Provides @IntoMap}) for the given
   * {@code key}, or an empty set if none exists.
   *
   * <p>For map multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Map<K, V>}
   *   <li> {@code Map<K, Provider<V>>}
   *   <li> {@code Map<K, Producer<V>>}
   *   <li> {@code Map<K, Produced<V>>}
   * </ul>
   *
   * <p>For set multibindings, the following request keys represent the same underlying binding and
   * will return the same results:
   * <ul>
   *   <li> {@code Set<V>}
   *   <li> {@code Set<Produced<V>>}
   * </ul>
   */
  ImmutableSet<ContributionBinding> multibindingContributions(Key key) {
    return multibindingContributions.get(unwrapMultibindingKey(key, processingEnv));
  }

  ImmutableSet<OptionalBindingDeclaration> optionalBindings(Key key) {
    return optionalBindings.get(key);
  }

  ImmutableSet<SubcomponentDeclaration> subcomponents(Key key) {
    return subcomponents.get(key);
  }

  ImmutableSet<Declaration> allDeclarations() {
    return ImmutableSet.<Declaration>builder()
        .addAll(bindings.values())
        .addAll(delegates.values())
        .addAll(multibindings.values())
        .addAll(optionalBindings.values())
        .addAll(subcomponents.values())
        .build();
  }

  static final class Factory {
    private final XProcessingEnv processingEnv;
    private final KeyFactory keyFactory;
    private final ModuleDescriptor.Factory moduleDescriptorFactory;

    @Inject
    Factory(
        XProcessingEnv processingEnv,
        KeyFactory keyFactory,
        ModuleDescriptor.Factory moduleDescriptorFactory) {
      this.processingEnv = processingEnv;
      this.keyFactory = keyFactory;
      this.moduleDescriptorFactory = moduleDescriptorFactory;
    }

    ComponentDeclarations create(
        Optional<ComponentDescriptor> parentDescriptor, ComponentDescriptor descriptor) {
      ImmutableSet.Builder<ContributionBinding> bindings = ImmutableSet.builder();
      ImmutableSet.Builder<DelegateDeclaration> delegates = ImmutableSet.builder();
      ImmutableSet.Builder<MultibindingDeclaration> multibindings = ImmutableSet.builder();
      ImmutableSet.Builder<OptionalBindingDeclaration> optionalBindings =ImmutableSet.builder();
      ImmutableSet.Builder<SubcomponentDeclaration> subcomponents = ImmutableSet.builder();

      bindings.addAll(descriptor.bindings());
      delegates.addAll(descriptor.delegateDeclarations());
      multibindings.addAll(descriptor.multibindingDeclarations());
      optionalBindings.addAll(descriptor.optionalBindingDeclarations());
      subcomponents.addAll(descriptor.subcomponentDeclarations());

      // Note: The implicit production modules are not included directly in the component descriptor
      // because we don't know whether to install them or not without knowing the parent component.
      for (ModuleDescriptor module : implicitProductionModules(descriptor, parentDescriptor)) {
        bindings.addAll(module.bindings());
        delegates.addAll(module.delegateDeclarations());
        multibindings.addAll(module.multibindingDeclarations());
        optionalBindings.addAll(module.optionalDeclarations());
        subcomponents.addAll(module.subcomponentDeclarations());
      }

      return new ComponentDeclarations(
          processingEnv,
          keyFactory,
          indexDeclarationsByKey(bindings.build()),
          indexDeclarationsByKey(delegates.build()),
          indexDeclarationsByKey(optionalBindings.build()),
          indexDeclarationsByKey(subcomponents.build()),
          // The @Multibinds declarations and @IntoSet/@IntoMap multibinding contributions are all
          // indexed by their "unwrapped" multibinding key (i.e. Map<K, V> or Set<V>) so that we
          // don't have to check multiple different keys to gather all of the contributions.
          indexDeclarationsByUnwrappedMultibindingKey(multibindings.build()),
          indexDeclarationsByUnwrappedMultibindingKey(multibindingContributions(bindings.build())),
          indexDeclarationsByUnwrappedMultibindingKey(
              multibindingContributions(delegates.build())));
    }

    /**
     * Returns all the modules that should be installed in the component. For production components
     * and production subcomponents that have a parent that is not a production component or
     * subcomponent, also includes the production monitoring module for the component and the
     * production executor module.
     */
    private ImmutableSet<ModuleDescriptor> implicitProductionModules(
        ComponentDescriptor descriptor, Optional<ComponentDescriptor> parentDescriptor) {
      return shouldIncludeImplicitProductionModules(descriptor, parentDescriptor)
          ? ImmutableSet.of(
              moduleDescriptorFactory.create(
                  DaggerSuperficialValidation.requireTypeElement(
                      processingEnv, generatedMonitoringModuleName(descriptor.typeElement()))),
              moduleDescriptorFactory.create(
                  processingEnv.requireTypeElement(XTypeNames.PRODUCTION_EXECTUTOR_MODULE)))
          : ImmutableSet.of();
    }

    private static boolean shouldIncludeImplicitProductionModules(
        ComponentDescriptor descriptor, Optional<ComponentDescriptor> parentDescriptor) {
      return descriptor.isProduction()
          && descriptor.isRealComponent()
          && (parentDescriptor.isEmpty() || !parentDescriptor.get().isProduction());
    }

    /** Indexes {@code bindingDeclarations} by {@link Declaration#key()}. */
    private static <T extends Declaration>
        ImmutableSetMultimap<Key, T> indexDeclarationsByKey(Iterable<T> declarations) {
      return ImmutableSetMultimap.copyOf(Multimaps.index(declarations, Declaration::key));
    }

    /** Indexes {@code bindingDeclarations} by the unwrapped multibinding key. */
    private <T extends Declaration> ImmutableSetMultimap<Key, T>
        indexDeclarationsByUnwrappedMultibindingKey(Iterable<T> declarations) {
      return ImmutableSetMultimap.copyOf(
          Multimaps.index(
              declarations,
              declaration ->
                  unwrapMultibindingKey(
                      declaration.key().withoutMultibindingContributionIdentifier(),
                      processingEnv)));
    }

    private static <T extends Declaration> ImmutableSet<T> multibindingContributions(
        ImmutableSet<T> declarations) {
      return declarations.stream()
          .filter(declaration -> declaration.key().multibindingContributionIdentifier().isPresent())
          .collect(toImmutableSet());
    }
  }

  /**
   * Returns a {@link Key} with the same qualifiers and multibinding identifier as the original key,
   * but with an unwrapped type.
   *
   * <p>In this case, an unwrapped type is a map or set where the value type has been stripped of a
   * leading framework type. If the given type is neither a map nor set type, then the original key
   * is returned.
   *
   * <p>The following map types have an unwrapped type equal to {@code Map<K, V>}:
   * <ul>
   *   <li> {@code Map<K, V>}
   *   <li> {@code Map<K, Provider<V>>}
   *   <li> {@code Map<K, Producer<V>>}
   *   <li> {@code Map<K, Produced<V>>}
   * </ul>
   *
   * <p>The following set types have an unwrapped type equal to {@code Set<V>}:
   * <ul>
   *   <li> {@code Set<V>}
   *   <li> {@code Set<Produced<V>>}
   * </ul>
   */
  private static Key unwrapMultibindingKey(Key multibindingKey, XProcessingEnv processingEnv) {
    XType type = multibindingKey.type().xprocessing();
    if (isValidMapMultibindingType(type)) {
      XTypeArgument mapKeyType = type.getTypeArguments().get(0);
      XTypeArgument mapValueType = type.getTypeArguments().get(1);
      Optional<XTypeArgument> unwrappedValueType =
          unwrapFrameworkTypeArgument(mapValueType, FrameworkTypes.MAP_VALUE_FRAMEWORK_TYPES);
      if (unwrappedValueType.isPresent()) {
        return multibindingKey.withType(
            DaggerType.from(
                processingEnv.getDeclaredType(
                    processingEnv.requireTypeElement(XTypeName.MAP),
                    mapKeyType,
                    unwrappedValueType.get())));
      }
    } else if (isValidSetMultibindingType(type)) {
      XTypeArgument setValueType = getOnlyElement(type.getTypeArguments());
      Optional<XTypeArgument> unwrappedValueType =
          unwrapFrameworkTypeArgument(setValueType, FrameworkTypes.SET_VALUE_FRAMEWORK_TYPES);
      if (unwrappedValueType.isPresent()) {
        return multibindingKey.withType(
            DaggerType.from(
                processingEnv.getDeclaredType(
                    processingEnv.requireTypeElement(XTypeName.SET), unwrappedValueType.get())));
      }
    }
    return multibindingKey;
  }

  private static boolean isValidMapMultibindingType(XType type) {
    return MapType.isMap(type)
        && !isRawParameterizedType(type)
        && type.getTypeArguments().size() == 2
        && !isEffectivelyWildcard(type.getTypeArguments().get(0))
        && !isEffectivelyWildcard(type.getTypeArguments().get(1));
  }

  private static boolean isValidSetMultibindingType(XType type) {
    return SetType.isSet(type)
        && !isRawParameterizedType(type)
        && type.getTypeArguments().size() == 1
        && !isEffectivelyWildcard(getOnlyElement(type.getTypeArguments()));
  }

  /**
   * Returns the given {@code typeArgument} with any framework type wrappers removed (preserving
   * outer variance via {@link XTypeArgument}), or {@link Optional#empty()} if it is not wrapped in
   * any of {@code frameworkTypeNames}.
   *
   * <p>For example, if {@code frameworkTypeNames} contains {@code Produced}, then {@code
   * Produced<Foo>} is unwrapped to {@code Foo}. And if {@code Provider<Lazy<Foo>>} is encountered,
   * we unwrap the {@code Provider} and {@code Lazy} layers and return {@code Foo}.
   */
  private static Optional<XTypeArgument> unwrapFrameworkTypeArgument(
      XTypeArgument typeArgument, ImmutableSet<XClassName> frameworkTypeNames) {
    if (isEffectivelyWildcard(typeArgument)) {
      return Optional.empty();
    }
    XType type = typeArgument.getType();
    if (!isDeclared(type) || isRawParameterizedType(type) || type.getTypeArguments().size() != 1) {
      return Optional.empty();
    }
    XClassName rawType = type.getTypeElement().asClassName();
    if (!frameworkTypeNames.contains(rawType)) {
      return Optional.empty();
    }
    // If we have a framework type, unwrap it.
    XTypeArgument unwrappedTypeArgument = unwrapType(type);

    // Account for Provider<Lazy<T>>:
    // If we just unwrapped Provider<T> and T is Lazy<U>, we need to unwrap Lazy<U> as well.
    if (providerTypeNames().contains(rawType)) {
      return Optional.of(
          unwrapFrameworkTypeArgument(unwrappedTypeArgument, ImmutableSet.of(LAZY))
              .orElse(unwrappedTypeArgument));
    }
    return Optional.of(unwrappedTypeArgument);
  }
}
