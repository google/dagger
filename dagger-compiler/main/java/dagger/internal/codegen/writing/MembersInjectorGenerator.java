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

package dagger.internal.codegen.writing;

import static com.google.common.base.Preconditions.checkState;
import static com.google.common.collect.Iterables.getOnlyElement;
import static dagger.internal.codegen.binding.SourceFiles.bindingTypeElementTypeVariableNames;
import static dagger.internal.codegen.binding.SourceFiles.generateBindingFieldsForDependencies;
import static dagger.internal.codegen.binding.SourceFiles.memberInjectedFieldSignatureForVariable;
import static dagger.internal.codegen.binding.SourceFiles.membersInjectorMethodName;
import static dagger.internal.codegen.binding.SourceFiles.membersInjectorNameForType;
import static dagger.internal.codegen.binding.SourceFiles.parameterizedGeneratedTypeNameForBinding;
import static dagger.internal.codegen.extension.DaggerStreams.presentValues;
import static dagger.internal.codegen.extension.DaggerStreams.toImmutableList;
import static dagger.internal.codegen.writing.GwtCompatibility.gwtIncompatibleAnnotation;
import static dagger.internal.codegen.writing.InjectionMethods.copyFrameworkParameter;
import static dagger.internal.codegen.writing.InjectionMethods.copyParameter;
import static dagger.internal.codegen.writing.InjectionMethods.copyParameters;
import static dagger.internal.codegen.xprocessing.Accessibility.isRawTypePubliclyAccessible;
import static dagger.internal.codegen.xprocessing.Accessibility.isTypeAccessibleFrom;
import static dagger.internal.codegen.xprocessing.Accessibility.isTypeAccessibleFromPublicApi;
import static dagger.internal.codegen.xprocessing.XAnnotationSpecs.Suppression.RAWTYPES;
import static dagger.internal.codegen.xprocessing.XAnnotationSpecs.suppressWarnings;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.makeParametersCodeBlock;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.toConcatenatedCodeBlock;
import static dagger.internal.codegen.xprocessing.XElements.asField;
import static dagger.internal.codegen.xprocessing.XElements.asMethod;
import static dagger.internal.codegen.xprocessing.XElements.asTypeElement;
import static dagger.internal.codegen.xprocessing.XElements.getSimpleName;
import static dagger.internal.codegen.xprocessing.XFunSpecs.constructorBuilder;
import static dagger.internal.codegen.xprocessing.XFunSpecs.getMethodReferenceName;
import static dagger.internal.codegen.xprocessing.XFunSpecs.methodBuilder;
import static dagger.internal.codegen.xprocessing.XTypeElements.typeVariableNames;
import static dagger.internal.codegen.xprocessing.XTypeNames.membersInjectorOf;
import static javax.lang.model.element.Modifier.FINAL;
import static javax.lang.model.element.Modifier.PRIVATE;
import static javax.lang.model.element.Modifier.PUBLIC;
import static javax.lang.model.element.Modifier.STATIC;

import androidx.room3.compiler.codegen.XAnnotationSpec;
import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XCodeBlock;
import androidx.room3.compiler.codegen.XFunSpec;
import androidx.room3.compiler.codegen.XParameterSpec;
import androidx.room3.compiler.codegen.XPropertySpec;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.codegen.XTypeSpec;
import androidx.room3.compiler.processing.XAnnotation;
import androidx.room3.compiler.processing.XElement;
import androidx.room3.compiler.processing.XFieldElement;
import androidx.room3.compiler.processing.XFiler;
import androidx.room3.compiler.processing.XMethodElement;
import androidx.room3.compiler.processing.XProcessingEnv;
import androidx.room3.compiler.processing.XType;
import androidx.room3.compiler.processing.XTypeElement;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import dagger.internal.codegen.base.SourceFileGenerator;
import dagger.internal.codegen.base.UniqueNameSet;
import dagger.internal.codegen.binding.MembersInjectionBinding;
import dagger.internal.codegen.binding.MembersInjectionBinding.InjectionSite;
import dagger.internal.codegen.binding.SourceFiles;
import dagger.internal.codegen.compileroption.CompilerOptions;
import dagger.internal.codegen.model.DaggerAnnotation;
import dagger.internal.codegen.model.DependencyRequest;
import dagger.internal.codegen.model.Key;
import dagger.internal.codegen.writing.InjectionMethods.InjectionSiteMethod;
import dagger.internal.codegen.xprocessing.Nullability;
import dagger.internal.codegen.xprocessing.XAnnotationSpecs;
import dagger.internal.codegen.xprocessing.XFunSpecs;
import dagger.internal.codegen.xprocessing.XParameterSpecs;
import dagger.internal.codegen.xprocessing.XPropertySpecs;
import dagger.internal.codegen.xprocessing.XTypeNames;
import dagger.internal.codegen.xprocessing.XTypeSpecs;
import java.util.Optional;
import javax.inject.Inject;

/**
 * Generates {@link MembersInjector} implementations from {@link MembersInjectionBinding} instances.
 */
public final class MembersInjectorGenerator extends SourceFileGenerator<MembersInjectionBinding> {
  private final CompilerOptions compilerOptions;
  private final SourceFiles sourceFiles;

  @Inject
  MembersInjectorGenerator(
      XFiler filer,
      CompilerOptions compilerOptions,
      SourceFiles sourceFiles,
      XProcessingEnv processingEnv) {
    super(filer, processingEnv);
    this.compilerOptions = compilerOptions;
    this.sourceFiles = sourceFiles;
  }

  @Override
  public XElement originatingElement(MembersInjectionBinding binding) {
    return binding.membersInjectedType();
  }

  @Override
  public ImmutableList<XTypeSpec> topLevelTypes(MembersInjectionBinding binding) {

    // We don't want to write out resolved bindings -- we want to write out the generic version.
    checkState(
        !binding.unresolved().isPresent(),
        "tried to generate a MembersInjector for a binding of a resolved generic type: %s",
        binding);

    XClassName generatedTypeName = membersInjectorNameForType(binding.membersInjectedType());
    ImmutableList<XTypeName> typeParameters = bindingTypeElementTypeVariableNames(binding);
    ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields =
        frameworkFields(binding, compilerOptions);
    XTypeSpecs.Builder injectorTypeBuilder =
        XTypeSpecs.classBuilder(generatedTypeName)
            .addModifiers(PUBLIC, FINAL)
            .addTypeVariableNames(typeParameters)
            .addAnnotation(qualifierMetadataAnnotation(binding))
            .addSuperinterface(membersInjectorOf(membersInjectedTypeName(binding)))
            .addProperties(frameworkFields.values())
            .addFunction(constructor(frameworkFields))
            .addFunction(createMethod(binding, frameworkFields))
            .addFunction(injectMembersMethod(binding, frameworkFields))
            .addFunctions(membersInjectionMethods(binding));

    gwtIncompatibleAnnotation(binding).ifPresent(injectorTypeBuilder::addAnnotation);

    return ImmutableList.of(injectorTypeBuilder.build());
  }

  private ImmutableList<XFunSpec> membersInjectionMethods(MembersInjectionBinding binding) {
    ImmutableList<InjectionSite> injectionSites =
        binding.injectionSites().stream()
            .filter(site -> site.enclosingTypeElement().equals(binding.membersInjectedType()))
            .collect(toImmutableList());
    UniqueNameSet methodNameSet = new UniqueNameSet();
    injectionSites.forEach(site -> methodNameSet.claim(membersInjectorMethodName(site)));
    return injectionSites.stream()
        .flatMap(site -> membersInjectionMethods(site, methodNameSet).stream())
        .collect(toImmutableList());
  }

  private ImmutableList<XFunSpec> membersInjectionMethods(
      InjectionSite injectionSite, UniqueNameSet methodNameSet) {
    String methodName = membersInjectorMethodName(injectionSite);
    switch (injectionSite.kind()) {
      case METHOD:
        return methodInjectionMethods(asMethod(injectionSite.element()), methodName, methodNameSet);
      case FIELD:
        Optional<XAnnotation> qualifier =
            // methods for fields have a single dependency request
            getOnlyElement(injectionSite.dependencies())
                .key()
                .qualifier()
                .map(DaggerAnnotation::xprocessing);
        return fieldInjectionMethods(
            asField(injectionSite.element()), methodName, qualifier, methodNameSet);
    }
    throw new AssertionError(injectionSite);
  }

  /**
   * Returns the static proxy method for method injection.
   *
   * <pre>{@code
   * public static void injectMethod(Instance instance, Foo foo, Bar bar) {
   *   instance.injectMethod(foo, bar);
   * }
   * }</pre>
   */
  private ImmutableList<XFunSpec> methodInjectionMethods(
      XMethodElement method, String methodName, UniqueNameSet methodNameSet) {
    XTypeElement enclosingType = asTypeElement(method.getEnclosingElement());
    XFunSpecs.Builder builder =
        methodBuilder(methodName)
            .varargs(method.isVarArgs())
            .addExceptions(method.getThrownTypes());

    UniqueNameSet parameterNameSet = new UniqueNameSet();
    XCodeBlock instance = copyInstance(builder, parameterNameSet, enclosingType.getType());
    XCodeBlock arguments =
        copyParameters(builder, parameterNameSet, method.getParameters(), compilerOptions);
    return buildStaticInjectionMethods(
        enclosingType,
        methodName,
        methodNameSet,
        method.isVarArgs(),
        builder,
        XCodeBlock.of("%L.%N(%L)", instance, getMethodReferenceName(method), arguments));
  }

  /**
   * Returns the static proxy method for field injection.
   *
   * <pre>{@code
   * public static void injectFoo(Instance instance, Foo foo) {
   *   instance.foo = foo;
   * }
   * }</pre>
   */
  private ImmutableList<XFunSpec> fieldInjectionMethods(
      XFieldElement field,
      String methodName,
      Optional<XAnnotation> qualifier,
      UniqueNameSet methodNameSet) {
    XTypeElement enclosingType = asTypeElement(field.getEnclosingElement());

    XFunSpecs.Builder builder =
        methodBuilder(methodName)
            .addAnnotation(
                XAnnotationSpec.builder(XTypeNames.INJECTED_FIELD_SIGNATURE)
                    .addMember("value", "%S", memberInjectedFieldSignatureForVariable(field))
                    .build());

    qualifier.ifPresent(builder::addAnnotation);

    UniqueNameSet parameterNameSet = new UniqueNameSet();
    XCodeBlock instance = copyInstance(builder, parameterNameSet, enclosingType.getType());
    XCodeBlock argument =
        copyParameters(builder, parameterNameSet, ImmutableList.of(field), compilerOptions);
    return buildStaticInjectionMethods(
        enclosingType,
        methodName,
        methodNameSet,
        /* isVarArgs= */ false,
        builder,
        XCodeBlock.of("%L.%N = %L", instance, getSimpleName(field), argument));
  }

  private ImmutableList<XFunSpec> buildStaticInjectionMethods(
      XTypeElement enclosingType,
      String methodName,
      UniqueNameSet methodNameSet,
      boolean isVarArgs,
      XFunSpecs.Builder builder,
      XCodeBlock body) {
    return ImmutableList.of(
        builder
            .addModifiers(PUBLIC, STATIC)
            .addTypeVariableNames(typeVariableNames(enclosingType))
            .addStatement("%L", body)
            .build());
  }

  private XCodeBlock copyInstance(
      XFunSpecs.Builder methodBuilder, UniqueNameSet parameterNameSet, XType type) {
    boolean isTypeNameAccessible = isRawTypePubliclyAccessible(type);
    XCodeBlock instance =
        copyParameter(
            methodBuilder,
            parameterNameSet.getUniqueName("instance"),
            type.asTypeName(),
            Nullability.NOT_NULLABLE,
            isTypeNameAccessible,
            compilerOptions);
    // If we had to cast the instance add an extra parenthesis incase we're calling a method on it.
    return isTypeNameAccessible ? instance : XCodeBlock.of("(%L)", instance);
  }

  /**
   * Returns the {@code MembersInjector} constructor.
   *
   * <pre>{@code
   * private MyClass_MembersInjector(
   *     Provider<Dep1> dep1Provider,
   *     Provider<Dep2> dep2Provider,
   *     // Note: The raw type can happen if Dep3 is injected in a super type and not accessible to
   *     // the parent. Ideally, we would have passed in the parent MembersInjector instance itself
   *     // which would have avoided this situation, but doing it now would cause version skew.
   *     @SuppressWarnings("RAW_TYPE") Provider dep3Provider) {
   *   this.dep1Provider = dep1Provider;
   *   this.dep2Provider = dep2Provider;
   *   this.dep3Provider = dep3Provider;
   * }
   * }</pre>
   */
  private XFunSpec constructor(ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields) {
    ImmutableList<XParameterSpec> parameters = constructorParameters(frameworkFields);
    return constructorBuilder()
        .addModifiers(PRIVATE)
        .addParameters(parameters)
        .addCode(
            parameters.stream()
                .map(
                    parameter ->
                        XCodeBlock.of(
                            "this.%1N = %1N;", parameter.getName())) // SUPPRESS_GET_NAME_CHECK
                .collect(toConcatenatedCodeBlock()))
        .build();
  }

  private ImmutableList<XParameterSpec> constructorParameters(
      ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields) {
    return frameworkFields.values().stream().map(XParameterSpecs::from).collect(toImmutableList());
  }

  /**
   * Returns the static {@code create} method for the {@code MembersInjector}.
   *
   * <pre>{@code
   * public static MyClass_MembersInjector create(
   *     Provider<Dep1> dep1Provider,
   *     Provider<Dep2> dep2Provider,
   *     // Note: The raw type can happen if Dep3 is injected in a super type and not accessible to
   *     // the parent. Ideally, we would have passed in the parent MembersInjector instance itself
   *     // which would have avoided this situation, but doing it now would cause version skew.
   *     @SuppressWarnings("RAW_TYPE") Provider dep3Provider) {
   *   return new MyClass_MembersInjector(dep1Provider, dep2Provider, dep3Provider);
   * }
   * }</pre>
   */
  private XFunSpec createMethod(
      MembersInjectionBinding binding,
      ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields) {
    // We use a static create method so that generated components can avoid having to refer to the
    // generic types of the factory. (Otherwise they may have visibility problems referring to the
    // types.)
    XFunSpecs.Builder createMethodBuilder =
        methodBuilder("create")
            .addModifiers(PUBLIC, STATIC)
            .addTypeVariableNames(bindingTypeElementTypeVariableNames(binding))
            .returns(membersInjectorOf(membersInjectedTypeName(binding)));

    ImmutableList.Builder<XCodeBlock> arguments = ImmutableList.builder();
    frameworkFields
        .forEach(
            (dependencyRequest, field) -> {
              String parameterName = field.getName(); // SUPPRESS_GET_NAME_CHECK
              XType dependencyType = dependencyRequest.key().type().xprocessing();
              arguments.add(
                  copyFrameworkParameter(
                      createMethodBuilder,
                      parameterName,
                      field.getType(),
                      Nullability.NOT_NULLABLE,
                      /* isTypeNameAccessible= */
                      isTypeAccessibleFromPublicApi(dependencyType, compilerOptions),
                      compilerOptions));
            });
    return createMethodBuilder
        .addStatement(
            "return %L",
            XCodeBlock.ofNewInstance(
                parameterizedGeneratedTypeNameForBinding(binding),
                "%L",
                makeParametersCodeBlock(arguments.build())))
        .build();
  }

  /**
   * Returns the {@code injectMembers} method for the {@code MembersInjector}.
   *
   * <pre>{@code
   * @Override
   * public void injectMembers(Thing instance) {
   *   injectDep1(instance, dep1Provider.get());
   *   injectSomeMethod(instance, dep2Provider.get());
   *   // This is a case where Dep3 is injected in the base class.
   *   MyBaseClass_MembersInjector.injectDep3(instance, dep3Provider.get());
   * }
   * }</pre>
   */
  private XFunSpec injectMembersMethod(
      MembersInjectionBinding binding,
      ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields) {
    ImmutableMap<DependencyRequest, XCodeBlock> dependencyCodeBlocks =
        sourceFiles.frameworkFieldUsages(binding.dependencies(), frameworkFields);
    XCodeBlock invokeInjectionSites =
        InjectionSiteMethod.invokeAll(
            binding,
            membersInjectorNameForType(binding.membersInjectedType()),
            XCodeBlock.of("instance"),
            membersInjectedTypeName(binding),
            dependencyCodeBlocks::get);
    return methodBuilder("injectMembers")
        .addModifiers(PUBLIC)
        .isOverride(true)
        .addParameter("instance", membersInjectedTypeName(binding))
        .addCode(invokeInjectionSites)
        .build();
  }

  private XAnnotationSpec qualifierMetadataAnnotation(MembersInjectionBinding binding) {
    XAnnotationSpecs.Builder builder = XAnnotationSpecs.builder(XTypeNames.QUALIFIER_METADATA);
    binding.injectionSites().stream()
        // filter out non-local injection sites. Injection sites for super types will be in their
        // own generated _MembersInjector class.
        .filter(
            injectionSite ->
                injectionSite.enclosingTypeElement().equals(binding.membersInjectedType()))
        .flatMap(injectionSite -> injectionSite.dependencies().stream())
        .map(DependencyRequest::key)
        .map(Key::qualifier)
        .flatMap(presentValues())
        .map(DaggerAnnotation::xprocessing)
        .map(XAnnotation::getQualifiedName)
        .distinct()
        .forEach(qualifier -> builder.addArrayMember("value", "%S", qualifier));
    return builder.build();
  }

  private XTypeName membersInjectedTypeName(MembersInjectionBinding binding) {
    XType membersInjectedType = binding.key().type().xprocessing();
    return isTypeAccessibleFromPublicApi(membersInjectedType, compilerOptions)
        ? membersInjectedType.asTypeName()
        : XTypeName.ANY_OBJECT;
  }

  private static ImmutableMap<DependencyRequest, XPropertySpec> frameworkFields(
      MembersInjectionBinding binding, CompilerOptions compilerOptions) {
    UniqueNameSet fieldNames = new UniqueNameSet();
    XClassName membersInjectorTypeName = membersInjectorNameForType(binding.membersInjectedType());
    ImmutableMap.Builder<DependencyRequest, XPropertySpec> builder = ImmutableMap.builder();
    generateBindingFieldsForDependencies(binding, compilerOptions)
        .forEach(
            (request, bindingField) -> {
              // If the dependency type is not visible to this members injector, then use the raw
              // framework type for the field.
              boolean useRawFrameworkType =
                  !isTypeAccessibleFrom(
                      request.key().type().xprocessing(), membersInjectorTypeName.getPackageName());
              XTypeName fieldType =
                  useRawFrameworkType ? bindingField.type().getRawTypeName() : bindingField.type();
              String fieldName = fieldNames.getUniqueName(bindingField.name());
              XPropertySpecs.Builder fieldBuilder =
                  XPropertySpecs.builder(fieldName, fieldType, PRIVATE, FINAL);
              if (useRawFrameworkType) {
                fieldBuilder.addAnnotation(suppressWarnings(RAWTYPES));
              }
              builder.put(request, fieldBuilder.build());
            });
    return builder.buildOrThrow();
  }
}
