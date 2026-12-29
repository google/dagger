/*
 * Copyright (C) 2018 The Dagger Authors.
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

import static com.google.common.base.Preconditions.checkNotNull;
import static com.google.common.collect.Iterables.getLast;
import static com.google.common.collect.Iterables.getOnlyElement;
import static dagger.internal.codegen.extension.DaggerStreams.toImmutableList;
import static dagger.internal.codegen.xprocessing.NullableTypeNames.appendTypeUseNullable;
import static dagger.internal.codegen.xprocessing.XAnnotationSpecs.Suppression.UNCHECKED;
import static dagger.internal.codegen.xprocessing.XAnnotationSpecs.suppressWarnings;
import static dagger.internal.codegen.xprocessing.XCodeBlocks.toParametersCodeBlock;
import static dagger.internal.codegen.xprocessing.XFunSpecs.constructorBuilder;
import static dagger.internal.codegen.xprocessing.XFunSpecs.methodBuilder;
import static javax.lang.model.element.Modifier.FINAL;
import static javax.lang.model.element.Modifier.PRIVATE;
import static javax.lang.model.element.Modifier.PUBLIC;
import static javax.lang.model.element.Modifier.STATIC;

import androidx.room3.compiler.codegen.XAnnotationSpec;
import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XCodeBlock;
import androidx.room3.compiler.codegen.XFunSpec;
import androidx.room3.compiler.codegen.XPropertySpec;
import androidx.room3.compiler.codegen.XTypeName;
import androidx.room3.compiler.codegen.XTypeSpec;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import dagger.internal.codegen.binding.ContributionBinding;
import dagger.internal.codegen.binding.FrameworkField;
import dagger.internal.codegen.compileroption.CompilerOptions;
import dagger.internal.codegen.model.BindingKind;
import dagger.internal.codegen.model.Key;
import dagger.internal.codegen.writing.ComponentImplementation.ShardImplementation;
import dagger.internal.codegen.writing.FrameworkFieldInitializer.FrameworkInstanceCreationExpression;
import dagger.internal.codegen.xprocessing.XCodeBlocks;
import dagger.internal.codegen.xprocessing.XFunSpecs;
import dagger.internal.codegen.xprocessing.XPropertySpecs;
import dagger.internal.codegen.xprocessing.XTypeNames;
import dagger.internal.codegen.xprocessing.XTypeSpecs;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Keeps track of all provider expression requests for a component.
 *
 * <p>The provider expression request will be satisfied by a single generated {@code Provider} class
 * that can provide instances for all types by switching on an id.
 */
final class SwitchingProviders {
  /**
   * Maps a {@link Key} to an instance of a {@link SwitchingProviderBuilder}. Each group of {@code
   * maxCasesPerClass} keys will share the same instance.
   */
  private final Map<Key, SwitchingProviderBuilder> switchingProviderBuilders =
      new LinkedHashMap<>();

  private final ShardImplementation shardImplementation;
  private final CompilerOptions compilerOptions;
  private final XTypeName typeVariable;
  private final int maxCasesPerSwitch;
  private final long maxCasesPerClass;

  SwitchingProviders(ShardImplementation shardImplementation, CompilerOptions compilerOptions) {
    this.shardImplementation = checkNotNull(shardImplementation);
    this.compilerOptions = checkNotNull(compilerOptions);
    this.maxCasesPerSwitch = compilerOptions.casesPerSwitchingProviderSwitch();
    this.maxCasesPerClass = (long) maxCasesPerSwitch * maxCasesPerSwitch;
    this.typeVariable =
        XTypeName.getTypeVariableName(
            "T",
            ImmutableList.of(
                appendTypeUseNullable(
                    XTypeName.ANY_OBJECT.copy(/* nullable= */ true),
                    XAnnotationSpec.of(XTypeNames.JSPECIFY_NULLABLE),
                    compilerOptions)));
  }

  /** Returns the framework instance creation expression for an inner switching provider class. */
  FrameworkInstanceCreationExpression newFrameworkInstanceCreationExpression(
      ContributionBinding binding, RequestRepresentation unscopedInstanceRequestRepresentation) {
    return new FrameworkInstanceCreationExpression() {
      @Override
      public XCodeBlock creationExpression() {
        return switchingProviderBuilders
            .computeIfAbsent(binding.key(), key -> getSwitchingProviderBuilder())
            .getNewInstanceCodeBlock(binding, unscopedInstanceRequestRepresentation);
      }
    };
  }

  static boolean isWrapped(ContributionBinding binding) {
    return binding.scope().isPresent() || binding.kind().equals(BindingKind.ASSISTED_FACTORY);
  }

  private SwitchingProviderBuilder getSwitchingProviderBuilder() {
    if (switchingProviderBuilders.size() % maxCasesPerClass == 0) {
      String name = shardImplementation.getUniqueClassName("SwitchingProviderImpl");
      SwitchingProviderBuilder switchingProviderBuilder =
          new SwitchingProviderBuilder(shardImplementation.name().nestedClass(name));
      shardImplementation.addTypeSupplier(switchingProviderBuilder::build);
      return switchingProviderBuilder;
    }
    return getLast(switchingProviderBuilders.values());
  }

  // TODO(bcorso): Consider just merging this class with SwitchingProviders.
  private final class SwitchingProviderBuilder {
    // Keep the switch cases ordered by switch id. The switch Ids are assigned in pre-order
    // traversal, but the switch cases are assigned in post-order traversal of the binding graph.
    private final Map<Integer, SwitchCase> switchCases = new TreeMap<>();
    private final Map<Key, Integer> switchIds = new HashMap<>();
    private final XClassName switchingProviderType;
    private XPropertySpec sharedSwitchingProviderProperty;

    SwitchingProviderBuilder(XClassName switchingProviderType) {
      this.switchingProviderType = checkNotNull(switchingProviderType);
    }

    private int getOrRegisterSwitchId(
        Key key, RequestRepresentation unscopedInstanceRequestRepresentation) {
      if (!switchIds.containsKey(key)) {
        int switchId = switchIds.size();
        switchIds.put(key, switchId);
        switchCases.put(
            switchId, createSwitchCase(key, unscopedInstanceRequestRepresentation));
      }
      return switchIds.get(key);
    }

    private XCodeBlock getNewInstanceCodeBlock(
        ContributionBinding binding, RequestRepresentation unscopedInstanceRequestRepresentation) {
      int id = getOrRegisterSwitchId(binding.key(), unscopedInstanceRequestRepresentation);

      if (isWrapped(binding)) {
        return XCodeBlock.of(
            "%T.provider(%N, %L)",
            switchingProviderWrapper(binding),
            getOrCreateSharedSwitchingProvider(),
            id);
      } else {
        return XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(
            switchingProviderTypeName(binding), "%L, %L", getComponentFieldsCodeBlock(), id);
      }
    }

    private XTypeName switchingProviderTypeName(ContributionBinding binding) {
      return switchingProviderType.parametrizedBy(
          FrameworkField.typeArgument(binding, compilerOptions));
    }

    private XPropertySpec getOrCreateSharedSwitchingProvider() {
      if (sharedSwitchingProviderProperty == null) {
        String fieldName = shardImplementation.getUniqueFieldName("sharedSwitchingProvider");
        XCodeBlock args = XCodeBlock.of("%L, -1", getComponentFieldsCodeBlock());
        sharedSwitchingProviderProperty =
            XPropertySpecs.builder(
                    fieldName,
                    switchingProviderType.parametrizedBy(
                        XTypeName.ANY_OBJECT.copy(/* nullable= */ true)))
                .addModifiers(PRIVATE)
                .build();
        shardImplementation.addField(
            ComponentImplementation.FieldSpecKind.FRAMEWORK_FIELD, sharedSwitchingProviderProperty);
        shardImplementation.addInitialization(
            XCodeBlocks.ofStatement(
                "this.%N = %L",
                sharedSwitchingProviderProperty,
                XCodeBlocks.ofNewInstanceWithInferredJavaTypeArguments(
                    sharedSwitchingProviderProperty.getType(), "%L", args)));
      }
      return sharedSwitchingProviderProperty;
    }

    private XClassName switchingProviderWrapper(ContributionBinding binding) {
      return binding.scope().isPresent() && !binding.scope().get().isReusable()
          ? XTypeNames.DOUBLE_CHECK_SWITCHING_PROVIDER
          : XTypeNames.SINGLE_CHECK_SWITCHING_PROVIDER;
    }

    private XCodeBlock getComponentFieldsCodeBlock() {
      return shardImplementation.componentFieldsByImplementation().values().stream()
          .map(field -> XCodeBlock.of("%N", field))
          .collect(toParametersCodeBlock());
    }

    private SwitchCase createSwitchCase(
        Key key, RequestRepresentation unscopedInstanceRequestRepresentation) {
      // TODO(bcorso): Try to delay calling getDependencyExpression() until we are writing out the
      // SwitchingProvider because calling it here makes FrameworkFieldInitializer think there's a
      // cycle when initializing SwitchingProviders which adds an unnecessary DelegateFactory.
      XCodeBlock instanceCodeBlock =
          unscopedInstanceRequestRepresentation
              .getDependencyExpression(switchingProviderType)
              .box()
              .codeBlock();

      // TODO(bcorso): Is there something else more useful than the key?
      return new SwitchCase(
          switchIds.get(key),
          key.toString(),
          XCodeBlock.of(
              "return %L", XCodeBlocks.ofUnparenthesizedCast(typeVariable, instanceCodeBlock)));
    }

    private XTypeSpec build() {
      XTypeSpecs.Builder builder =
          XTypeSpecs.classBuilder(switchingProviderType)
              .addModifiers(PRIVATE, FINAL, STATIC)
              .addTypeVariable(typeVariable)
              .addSuperinterface(XTypeNames.SWITCHING_PROVIDER.parametrizedBy(typeVariable))
              .addSuperinterface(XTypeNames.DAGGER_PROVIDER.parametrizedBy(typeVariable))
              .addFunctions(getMethods());

      // The SwitchingProvider constructor lists all component parameters first and switch id last.
      XFunSpecs.Builder constructor = constructorBuilder();
      Stream.concat(
              shardImplementation.componentFieldsByImplementation().values().stream(),
              Stream.of(XPropertySpecs.of("id", XTypeName.PRIMITIVE_INT, PRIVATE, FINAL)))
          .forEach(
              field -> {
                builder.addProperty(field);
                constructor.addParameter(
                    field.getName(), field.getType()); // SUPPRESS_GET_NAME_CHECK
                constructor.addStatement("this.%1N = %1N", field);
              });

      return builder.addFunction(constructor.build()).build();
    }

    private ImmutableList<XFunSpec> getMethods() {
      ImmutableList<XCodeBlock> switchCodeBlockPartitions = switchCodeBlockPartitions();
      ImmutableList.Builder<XFunSpec> getMethods = ImmutableList.builder();

      // Add the no-arg get() method for Provider interface
      getMethods.add(
          methodBuilder("get")
              .isOverride(true)
              .addModifiers(PUBLIC)
              .returns(typeVariable)
              .addStatement("return get(id)")
              .build());

      if (switchCodeBlockPartitions.size() == 1) {
        // The case amount does not exceed maxCasesPerSwitch, so no need for extra get methods.
        return getMethods
            .add(
                methodBuilder("get")
                    .isOverride(true)
                    .addModifiers(PUBLIC)
                    .addParameter("id", XTypeName.PRIMITIVE_INT)
                    .addAnnotation(suppressWarnings(UNCHECKED))
                    .returns(typeVariable)
                    .addCode(getOnlyElement(switchCodeBlockPartitions))
                    .build())
            .build();
      }

      // This is the main public "get" method that will route to private getter methods.
      XCodeBlocks.SwitchBuilder routerSwitch =
          XCodeBlocks.switchBuilder("id / %L", maxCasesPerSwitch);
      for (int i = 0; i < switchCodeBlockPartitions.size(); i++) {
        XFunSpec method =
            methodBuilder("get" + i)
                .addModifiers(PRIVATE)
                .addParameter("id", XTypeName.PRIMITIVE_INT)
                .addAnnotation(suppressWarnings(UNCHECKED))
                .returns(typeVariable)
                .addCode(switchCodeBlockPartitions.get(i))
                .build();
        getMethods.add(method);
        routerSwitch.addCase(XCodeBlock.of("%L", i), XCodeBlock.of("return %N(id)", method));
      }
      routerSwitch.addDefault(throwAssertionError());

      XFunSpec routerMethod =
          methodBuilder("get")
              .isOverride(true)
              .addModifiers(PUBLIC)
              .addParameter("id", XTypeName.PRIMITIVE_INT)
              .returns(typeVariable)
              .addCode(routerSwitch.build())
              .build();

      return getMethods.add(routerMethod).build();
    }

    private ImmutableList<XCodeBlock> switchCodeBlockPartitions() {
      return Lists.partition(ImmutableList.copyOf(switchCases.values()), maxCasesPerSwitch)
          .stream()
          .map(
              partitionCases -> {
                XCodeBlocks.SwitchBuilder partitionSwitch = XCodeBlocks.switchBuilder("id");
                for (SwitchCase switchCase : partitionCases) {
                  partitionSwitch.addCase(
                      XCodeBlock.of("%L", switchCase.id), switchCase.comment, switchCase.statement);
                }
                return partitionSwitch.addDefault(throwAssertionError()).build();
              })
          .collect(toImmutableList());
    }
  }

  private static XCodeBlock throwAssertionError() {
    return XCodeBlock.of("throw %L", XCodeBlock.ofNewInstance(XTypeNames.ASSERTION_ERROR, "id"));
  }

  private static final class SwitchCase {
    final int id;
    final String comment;
    final XCodeBlock statement;

    SwitchCase(int id, String comment, XCodeBlock statement) {
      this.id = id;
      this.comment = comment;
      this.statement = statement;
    }
  }
}
