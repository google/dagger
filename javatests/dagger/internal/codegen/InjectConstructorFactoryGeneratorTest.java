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

package dagger.internal.codegen;

import androidx.room3.compiler.processing.XProcessingEnv;
import androidx.room3.compiler.processing.util.CompilationResultSubject;
import androidx.room3.compiler.processing.util.Source;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import dagger.testing.compile.CompilerTests;
import dagger.testing.compile.CompilerTests.DaggerCompiler;
import dagger.testing.golden.GoldenFileRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

@RunWith(Parameterized.class)
// TODO(gak): add tests for generation in the default package.
public final class InjectConstructorFactoryGeneratorTest {
  private static final Source QUALIFIER_A =
        CompilerTests.javaSource("test.QualifierA",
          "package test;",
          "",
          "import javax.inject.Qualifier;",
          "",
          "@Qualifier @interface QualifierA {}");
  private static final Source QUALIFIER_B =
        CompilerTests.javaSource("test.QualifierB",
          "package test;",
          "",
          "import javax.inject.Qualifier;",
          "",
          "@Qualifier @interface QualifierB {}");
  private static final Source SCOPE_A =
        CompilerTests.javaSource("test.ScopeA",
          "package test;",
          "",
          "import javax.inject.Scope;",
          "",
          "@Scope @interface ScopeA {}");
  private static final Source SCOPE_B =
        CompilerTests.javaSource("test.ScopeB",
          "package test;",
          "",
          "import javax.inject.Scope;",
          "",
          "@Scope @interface ScopeB {}");

  @Rule public GoldenFileRule goldenFileRule = new GoldenFileRule();

  @Parameters(name = "{0}")
  public static ImmutableList<Object[]> parameters() {
    return CompilerMode.TEST_PARAMETERS;
  }

  private final CompilerMode compilerMode;

  public InjectConstructorFactoryGeneratorTest(CompilerMode compilerMode) {
    this.compilerMode = compilerMode;
  }

  private DaggerCompiler daggerCompiler(Source... sources) {
    return CompilerTests.daggerCompiler(sources)
        .withProcessingOptions(compilerMode.processorOptions());
  }

  @Test public void injectOnPrivateConstructor() {
    Source file =
        CompilerTests.javaSource(
            "test.PrivateConstructor",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PrivateConstructor {",
            "  @Inject private PrivateConstructor() {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      "Dagger does not support injection into private constructors")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void injectConstructorOnInnerClass() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class OuterClass {",
            "  class InnerClass {",
            "    @Inject InnerClass() {}",
            "  }",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      "@Inject constructors are invalid on inner classes. "
                          + "Did you mean to make the class static?")
                  .onSource(file)
                  .onLine(7);
            });
  }

  @Test public void injectConstructorOnAbstractClass() {
    Source file =
        CompilerTests.javaSource(
            "test.AbstractClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "abstract class AbstractClass {",
            "  @Inject AbstractClass() {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      "@Inject is nonsense on the constructor of an abstract class")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void injectConstructorOnGenericClass() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<T> {",
            "  @Inject GenericClass(T t) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test public void fieldAndMethodGenerics() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A, B> {",
            "  @Inject A a;",
            "",
            "  @Inject GenericClass() {}",
            "",
            "  @Inject void register(B b) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test public void genericClassWithNoDependencies() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<T> {",
            "  @Inject GenericClass() {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test public void twoGenericTypes() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A, B> {",
            "  @Inject GenericClass(A a, B b) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test public void boundedGenerics() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import java.util.List;",
            "",
            "class GenericClass<A extends Number & Comparable<A>,",
            "    B extends List<? extends String>,",
            "    C extends List<? super String>> {",
            "  @Inject GenericClass(A a, B b, C c) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test
  public void boundedGenerics_withPackagePrivateDependency() {
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import java.util.List;",
            "",
            "class GenericClass<A extends Bar> {",
            "  @Inject GenericClass(A a, Bar bar) {}",
            "}");
    Source packagePrivateBar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "interface Bar {}");
    daggerCompiler(genericClass, packagePrivateBar)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test
  public void boundedGenerics_withPublicTypeArgumentAndPackagePrivateBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Usage;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import java.util.List;",
            "",
            "class GenericClass<A extends Bar> {",
            "  @Inject GenericClass(A a) {}",
            "}");
    Source foo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Foo implements Bar {",
            "  @Inject Foo() {}",
            "}");
    Source packagePrivateBar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "interface Bar {}");
    daggerCompiler(component, usage, genericClass, foo, packagePrivateBar)
        .compile(subject -> {
          subject.hasErrorCount(0);
          assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
          subject.generatedSource(goldenFileRule.goldenSource("other/DaggerMyComponent"));
        });
  }

  @Test
  public void boundedGenerics_withPackagePrivateTypeArgumentAndPublicBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Usage;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A extends Bar> {",
            "  @Inject GenericClass(A a) {}",
            "}");
    Source packagePrivateFoo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class Foo implements Bar {",
            "  @Inject Foo() {}",
            "}");
    Source bar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "public interface Bar {}");
    daggerCompiler(component, usage, genericClass, packagePrivateFoo, bar)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
              subject.generatedSource(goldenFileRule.goldenSource("other/DaggerMyComponent"));
            });
  }

  @Test
  public void boundedGenerics_withPackagePrivateTypeArgumentAndNonCyclicRecursiveBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.BarModule;",
            "import test.Usage;",
            "",
            "@Component(modules = {BarModule.class})",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo, Bar<Foo>> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<T1, T2 extends Bar<T1>> {",
            "  @Inject GenericClass(T1 t1, T2 t2) {}",
            "}");
    Source packagePrivateFoo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class Foo {",
            "  @Inject Foo() {}",
            "}");
    Source bar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "public interface Bar<T> {}");
    Source barModule =
        CompilerTests.javaSource(
            "test.BarModule",
            "package test;",
            "",
            "import dagger.Module;",
            "import dagger.Provides;",
            "",
            "@Module",
            "public interface BarModule {",
            "  @Provides static Bar<Foo> provideBar() { return null; }",
            "}");
    daggerCompiler(component, usage, genericClass, packagePrivateFoo, bar, barModule)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
              subject.generatedSource(goldenFileRule.goldenSource("other/DaggerMyComponent"));
            });
  }

  @Test
  public void boundedGenerics_withPackagePrivateTypeArgumentAndPackagePrivateBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Usage;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A extends Bar> {",
            "  @Inject GenericClass(A a) {}",
            "}");
    Source packagePrivateFoo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class Foo implements Bar {",
            "  @Inject Foo() {}",
            "}");
    Source packagePrivateBar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "interface Bar {}");
    daggerCompiler(component, usage, genericClass, packagePrivateFoo, packagePrivateBar)
        .compile(subject -> subject.hasErrorCount(0));
  }

  @Test
  public void boundedGenerics_withPackagePrivateTypeArgumentAndIntersectionBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Usage;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A extends Bar & Baz> {",
            "  @Inject GenericClass(A a) {}",
            "}");
    Source packagePrivateFoo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class Foo implements Bar, Baz {",
            "  @Inject Foo() {}",
            "}");
    Source bar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "public interface Bar {}");
    Source baz =
        CompilerTests.javaSource(
            "test.Baz",
            "package test;",
            "",
            "public interface Baz {}");
    daggerCompiler(component, usage, genericClass, packagePrivateFoo, bar, baz)
        .compile(subject -> subject.hasErrorCount(0));
  }

  @Test
  public void boundedGenerics_withPackagePrivateTypeArgumentAndCyclicRecursiveBounds() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Usage;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Usage usage();",
            "}");
    Source usage =
        CompilerTests.javaSource(
            "test.Usage",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Usage {",
            "  @Inject Usage(GenericClass<Foo> genericClass) {}",
            "}");
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class GenericClass<A extends Bar<A>> {",
            "  @Inject GenericClass(A a) {}",
            "}");
    Source packagePrivateFoo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class Foo implements Bar<Foo> {",
            "  @Inject Foo() {}",
            "}");
    Source bar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "public interface Bar<T> {}");
    daggerCompiler(component, usage, genericClass, packagePrivateFoo, bar)
        .compile(subject -> subject.hasErrorCount(0));
  }

  @Test
  public void boundedGenericClassWithNoDependencies() {
    Source genericClass =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class GenericClass<A extends Bar<A>> {",
            "  @Inject GenericClass() {}",
            "}");
    Source packagePrivateBar =
        CompilerTests.javaSource("test.Bar", "package test;", "", "interface Bar<T> {}");
    daggerCompiler(genericClass, packagePrivateBar)
        .compile(subject -> {
          subject.hasErrorCount(0);
          assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
        });
  }

  @Test
  public void publicTypeWithPublicAndPackagePrivateDependencies() {
    Source component =
        CompilerTests.javaSource(
            "other.MyComponent",
            "package other;",
            "",
            "import dagger.Component;",
            "import test.Foo;",
            "",
            "@Component",
            "interface MyComponent {",
            "  Foo foo();",
            "}");
    Source foo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class Foo {",
            "  @Inject Foo(",
            "      PublicDep publicDep,",
            "      PackagePrivateDep packagePrivateDep,",
            "      GenericDep<PublicDep> genericPublicDep,",
            "      GenericDep<PackagePrivateDep> genericPackagePrivateDep) {}",
            "}");
    Source publicDep =
        CompilerTests.javaSource(
            "test.PublicDep",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class PublicDep {",
            "  @Inject PublicDep() {}",
            "}");
    Source packagePrivateDep =
        CompilerTests.javaSource(
            "test.PackagePrivateDep",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PackagePrivateDep {",
            "  @Inject PackagePrivateDep() {}",
            "}");
    Source genericDep =
        CompilerTests.javaSource(
            "test.GenericDep",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class GenericDep<T> {",
            "  @Inject GenericDep(T t) {}",
            "}");
    daggerCompiler(component, foo, publicDep, packagePrivateDep, genericDep)
        .compile(subject -> {
          subject.hasErrorCount(0);
          assertSourceMatchesGolden(subject, "test/Foo_Factory");
          assertSourceMatchesGolden(subject, "test/GenericDep_Factory");
          subject.generatedSource(goldenFileRule.goldenSource("other/DaggerMyComponent"));
        });
  }

  @Test
  public void packagePrivateDependency() {
    Source foo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import java.util.List;",
            "",
            "class Foo {",
            "  @Inject Foo(Bar bar) {}",
            "}");
    Source packagePrivateBar =
        CompilerTests.javaSource(
            "test.Bar",
            "package test;",
            "",
            "interface Bar {}");
    daggerCompiler(foo, packagePrivateBar)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/Foo_Factory");
            });
  }

  @Test public void multipleSameTypesWithGenericsAndQualifiersAndLazies() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Provider;",
            "import dagger.Lazy;",
            "",
            "class GenericClass<A, B> {",
            "  @Inject GenericClass(A a, A a2, Provider<A> pa, @QualifierA A qa, Lazy<A> la, ",
            "                       String s, String s2, Provider<String> ps, ",
            "                       @QualifierA String qs, Lazy<String> ls,",
            "                       B b, B b2, Provider<B> pb, @QualifierA B qb, Lazy<B> lb) {}",
            "}");
    daggerCompiler(file, QUALIFIER_A)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/GenericClass_Factory");
            });
  }

  @Test
  public void inaccessibleMembersInjectorDependency() throws Exception {
    Source superType =
        CompilerTests.javaSource(
            "other.SuperType",
            "package other;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class SuperType {",
            "  @Inject InaccessibleType inaccessibleType;",
            "}");
    Source inaccessibleType =
        CompilerTests.javaSource(
            "other.InaccessibleType",
            "package other;",
            "",
            "import javax.inject.Inject;",
            "",
            "interface InaccessibleType {}");
    Source subType =
        CompilerTests.javaSource(
            "test.SubType",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import other.SuperType;",
            "",
            "public class SubType extends SuperType {",
            "  @Inject SubType() {}",
            "}");
    daggerCompiler(superType, inaccessibleType, subType)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/SubType_Factory");
            });
  }

  @Test public void multipleInjectConstructors() {
    Source file =
        CompilerTests.javaSource(
            "test.TooManyInjectConstructors",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class TooManyInjectConstructors {",
            "  @Inject TooManyInjectConstructors() {}",
            "  TooManyInjectConstructors(int i) {}",
            "  @Inject TooManyInjectConstructors(String s) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      "Type test.TooManyInjectConstructors may only contain one injected "
                          + "constructor. Found: ["
                          + "@Inject test.TooManyInjectConstructors(), "
                          + "@Inject test.TooManyInjectConstructors(String)"
                          + "]")
                  .onSource(file)
                  .onLine(5);
            });
  }

  @Test public void multipleQualifiersOnInjectConstructorParameter() {
    Source file =
        CompilerTests.javaSource(
            "test.MultipleQualifierConstructorParam",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class MultipleQualifierConstructorParam {",
            "  @Inject MultipleQualifierConstructorParam(",
            "      @QualifierA",
            "      @QualifierB",
            "      String s) {}",
            "}");
    daggerCompiler(file, QUALIFIER_A, QUALIFIER_B)
        .compile(
            subject -> {
              subject.hasErrorCount(2);
              if (CompilerTests.backend(subject) == XProcessingEnv.Backend.KSP) {
                // TODO(b/381557487): KSP2 reports the error on the parameter instead of the
                // the annotation.
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(9);
              } else {
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(7);
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(8);
              }
            });
  }

  @Test public void injectConstructorOnClassWithMultipleScopes() {
    Source file =
        CompilerTests.javaSource(
            "test.MultipleScopeClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "@ScopeA",
            "@ScopeB",
            "class MultipleScopeClass {",
            "  @Inject MultipleScopeClass() {}",
            "}");
    daggerCompiler(file, SCOPE_A, SCOPE_B)
        .compile(
            subject -> {
              subject.hasErrorCount(2);
              subject.hasErrorContaining("A single binding may not declare more than one @Scope")
                  .onSource(file)
                  .onLine(5);
              subject.hasErrorContaining("A single binding may not declare more than one @Scope")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void injectConstructorWithQualifier() {
    Source file =
        CompilerTests.javaSource(
            "test.MultipleScopeClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class MultipleScopeClass {",
            "  @Inject",
            "  @QualifierA",
            "  @QualifierB",
            "  MultipleScopeClass() {}",
            "}");
    daggerCompiler(file, QUALIFIER_A, QUALIFIER_B)
        .compile(
            subject -> {
              subject.hasErrorCount(2);
              subject.hasErrorContaining(
                      "@Qualifier annotations are not allowed on @Inject constructors")
                  .onSource(file)
                  .onLine(7);
              subject.hasErrorContaining(
                      "@Qualifier annotations are not allowed on @Inject constructors")
                  .onSource(file)
                  .onLine(8);
            });
  }

  @Test public void injectConstructorWithCheckedExceptionsError() {
    Source file =
        CompilerTests.javaSource(
            "test.CheckedExceptionClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class CheckedExceptionClass {",
            "  @Inject CheckedExceptionClass() throws Exception {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      "Dagger does not support checked exceptions on @Inject constructors")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void injectConstructorWithCheckedExceptionsWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.CheckedExceptionClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class CheckedExceptionClass {",
            "  @Inject CheckedExceptionClass() throws Exception {}",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.privateMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              subject.hasWarningCount(1);
              subject.hasWarningContaining(
                      "Dagger does not support checked exceptions on @Inject constructors")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void privateInjectClassError() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "final class OuterClass {",
            "  private static final class InnerClass {",
            "    @Inject InnerClass() {}",
            "  }",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into private classes")
                  .onSource(file)
                  .onLine(7);
            });
  }

  @Test public void privateInjectClassWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "final class OuterClass {",
            "  private static final class InnerClass {",
            "    @Inject InnerClass() {}",
            "  }",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.privateMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              subject.hasWarningCount(1);
              subject.hasWarningContaining("Dagger does not support injection into private classes")
                  .onSource(file)
                  .onLine(7);
            });
  }

  @Test public void nestedInPrivateInjectClassError() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "final class OuterClass {",
            "  private static final class MiddleClass {",
            "    static final class InnerClass {",
            "      @Inject InnerClass() {}",
            "    }",
            "  }",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into private classes")
                  .onSource(file)
                  .onLine(8);
            });
  }

  @Test public void nestedInPrivateInjectClassWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterClass",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "final class OuterClass {",
            "  private static final class MiddleClass {",
            "    static final class InnerClass {",
            "      @Inject InnerClass() {}",
            "    }",
            "  }",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.privateMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              subject.hasWarningCount(1);
              subject.hasWarningContaining("Dagger does not support injection into private classes")
                  .onSource(file)
                  .onLine(8);
            });
  }

  @Test public void finalInjectField() {
    Source file =
        CompilerTests.javaSource(
            "test.FinalInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class FinalInjectField {",
            "  @Inject final String s;",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("@Inject fields may not be final")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void privateInjectFieldError() {
    Source file =
        CompilerTests.javaSource(
            "test.PrivateInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PrivateInjectField {",
            "  @Inject private String s;",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into private fields")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void privateInjectFieldWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.PrivateInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PrivateInjectField {",
            "  @Inject private String s;",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.privateMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              // TODO: Verify warning message when supported
              // subject.hasWarningCount(1);
            });
  }

  @Test public void staticInjectFieldError() {
    Source file =
        CompilerTests.javaSource(
            "test.StaticInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class StaticInjectField {",
            "  @Inject static String s;",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into static fields")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void staticInjectFieldWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.StaticInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class StaticInjectField {",
            "  @Inject static String s;",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.staticMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              // TODO: Verify warning message when supported
              // subject.hasWarningCount(1);
            });
  }

  @Test public void multipleQualifiersOnField() {
    Source file =
        CompilerTests.javaSource(
            "test.MultipleQualifierInjectField",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class MultipleQualifierInjectField {",
            "  @Inject",
            "  @QualifierA",
            "  @QualifierB",
            "  String s;",
            "}");
    daggerCompiler(file, QUALIFIER_A, QUALIFIER_B)
        .compile(
            subject -> {
              subject.hasErrorCount(2);
              subject.hasErrorContaining(
                      "A single dependency request may not use more than one @Qualifier")
                  .onSource(file)
                  .onLine(7);
              subject.hasErrorContaining(
                      "A single dependency request may not use more than one @Qualifier")
                  .onSource(file)
                  .onLine(8);
            });
  }

  @Test public void abstractInjectMethod() {
    Source file =
        CompilerTests.javaSource(
            "test.AbstractInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "abstract class AbstractInjectMethod {",
            "  @Inject abstract void method();",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Methods with @Inject may not be abstract")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void privateInjectMethodError() {
    Source file =
        CompilerTests.javaSource(
            "test.PrivateInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PrivateInjectMethod {",
            "  @Inject private void method(){}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into private methods")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void privateInjectMethodWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.PrivateInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class PrivateInjectMethod {",
            "  @Inject private void method(){}",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.privateMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              // TODO: Verify warning message when supported
              // subject.hasWarningCount(1);
            });
  }

  @Test public void staticInjectMethodError() {
    Source file =
        CompilerTests.javaSource(
            "test.StaticInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class StaticInjectMethod {",
            "  @Inject static void method(){}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Dagger does not support injection into static methods")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void staticInjectMethodWarning() {
    Source file =
        CompilerTests.javaSource(
            "test.StaticInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class StaticInjectMethod {",
            "  @Inject static void method(){}",
            "}");
    daggerCompiler(file)
        .withProcessingOptions(ImmutableMap.of("dagger.staticMemberValidation", "WARNING"))
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              // TODO: Verify warning message when supported
              // subject.hasWarningCount(1);
            });
  }

  @Test public void genericInjectMethod() {
    Source file =
        CompilerTests.javaSource(
            "test.GenericInjectMethod",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class AbstractInjectMethod {",
            "  @Inject <T> void method();",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Methods with @Inject may not declare type parameters")
                  .onSource(file)
                  .onLine(6);
            });
  }

  @Test public void multipleQualifiersOnInjectMethodParameter() {
    Source file =
        CompilerTests.javaSource(
            "test.MultipleQualifierMethodParam",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class MultipleQualifierMethodParam {",
            "  @Inject void method(",
            "      @QualifierA",
            "      @QualifierB",
            "      String s) {}",
            "}");
    daggerCompiler(file, QUALIFIER_A, QUALIFIER_B)
        .compile(
            subject -> {
              subject.hasErrorCount(2);
              if (CompilerTests.backend(subject) == XProcessingEnv.Backend.KSP) {
                // TODO(b/381557487): KSP2 reports the error on the parameter instead of the
                // the annotation.
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(9);
              } else {
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(7);
                subject.hasErrorContaining(
                        "A single dependency request may not use more than one @Qualifier")
                    .onSource(file)
                    .onLine(8);
              }
            });
  }

  @Test public void injectConstructorDependsOnProduced() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Produced;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject A(Produced<String> str) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Produced may only be injected in @Produces methods");
            });
  }

  @Test public void injectConstructorDependsOnProducer() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Producer;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject A(Producer<String> str) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Producer may only be injected in @Produces methods");
            });
  }

  @Test public void injectFieldDependsOnProduced() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Produced;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject Produced<String> str;",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Produced may only be injected in @Produces methods");
            });
  }

  @Test public void injectFieldDependsOnProducer() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Producer;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject Producer<String> str;",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Producer may only be injected in @Produces methods");
            });
  }

  @Test public void injectMethodDependsOnProduced() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Produced;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject void inject(Produced<String> str) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Produced may only be injected in @Produces methods");
            });
  }

  @Test public void injectMethodDependsOnProducer() {
    Source file =
        CompilerTests.javaSource(
            "test.A",
            "package test;",
            "",
            "import dagger.producers.Producer;",
            "import javax.inject.Inject;",
            "",
            "final class A {",
            "  @Inject void inject(Producer<String> str) {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining("Producer may only be injected in @Produces methods");
            });
  }


  @Test public void injectConstructor() {
    Source file =
        CompilerTests.javaSource("test.InjectConstructor",
        "package test;",
        "",
        "import javax.inject.Inject;",
        "",
        "class InjectConstructor {",
        "  @Inject InjectConstructor(String s) {}",
        "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/InjectConstructor_Factory");
            });
  }

  @Test public void injectConstructorAndMembersInjection() {
    Source file =
        CompilerTests.javaSource("test.AllInjections",
        "package test;",
        "",
        "import javax.inject.Inject;",
        "",
        "class AllInjections {",
        "  @Inject String s;",
        "  @Inject AllInjections(String s) {}",
        "  @Inject void s(String s) {}",
        "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/AllInjections_Factory");
            });
  }

  @Test
  public void wildcardDependency() {
    Source file =
        CompilerTests.javaSource("test.InjectConstructor",
        "package test;",
        "",
        "import java.util.List;",
        "import javax.inject.Inject;",
        "",
        "class InjectConstructor {",
        "  @Inject InjectConstructor(List<?> objects) {}",
        "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/InjectConstructor_Factory");
            });
  }

  @Test
  public void basicNameCollision() {
    Source factoryFile =
        CompilerTests.javaSource("other.pkg.Factory",
        "package other.pkg;",
        "",
        "public class Factory {}");
    Source file =
        CompilerTests.javaSource("test.InjectConstructor",
        "package test;",
        "",
        "import javax.inject.Inject;",
        "import other.pkg.Factory;",
        "",
        "class InjectConstructor {",
        "  @Inject InjectConstructor(Factory factory) {}",
        "}");
    daggerCompiler(factoryFile, file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/InjectConstructor_Factory");
            });
  }

  @Test
  public void nestedNameCollision() {
    Source factoryFile =
        CompilerTests.javaSource("other.pkg.Outer",
        "package other.pkg;",
        "",
        "public class Outer {",
        "  public class Factory {}",
        "}");
    Source file =
        CompilerTests.javaSource("test.InjectConstructor",
        "package test;",
        "",
        "import javax.inject.Inject;",
        "import other.pkg.Outer;",
        "",
        "class InjectConstructor {",
        "  @Inject InjectConstructor(Outer.Factory factory) {}",
        "}");
    daggerCompiler(factoryFile, file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/InjectConstructor_Factory");
            });
  }

  @Test
  public void samePackageNameCollision() {
    Source samePackageInterface =
        CompilerTests.javaSource(
            "test.CommonName",
            "package test;",
            "",
            "public interface CommonName {}");
    Source differentPackageInterface =
        CompilerTests.javaSource(
            "other.pkg.CommonName",
            "package other.pkg;",
            "",
            "public interface CommonName {}");
    Source file =
        CompilerTests.javaSource(
            "test.InjectConstructor",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "class InjectConstructor implements CommonName {",
            "  @Inject InjectConstructor("
                + "other.pkg.CommonName otherPackage, CommonName samePackage) {}",
            "}");
    daggerCompiler(samePackageInterface, differentPackageInterface, file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/InjectConstructor_Factory");
            });
  }

  @Test
  public void noDeps() {
    Source file =
        CompilerTests.javaSource(
            "test.SimpleType",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "final class SimpleType {",
            "  @Inject SimpleType() {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/SimpleType_Factory");
            });
  }

  @Test public void simpleComponentWithNesting() {
    Source file =
        CompilerTests.javaSource(
            "test.OuterType",
            "package test;",
            "",
            "import dagger.Component;",
            "import javax.inject.Inject;",
            "",
            "final class OuterType {",
            "  static class A {",
            "    @Inject A() {}",
            "  }",
            "  static class B {",
            "    @Inject A a;",
            "  }",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/OuterType_A_Factory");
            });
  }

  @Test
  public void testScopedMetadata() throws Exception {
    Source file =
        CompilerTests.javaSource(
            "test.ScopedBinding",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Singleton;",
            "",
            "@Singleton",
            "class ScopedBinding {",
            "  @Inject",
            "  ScopedBinding() {}",
            "}");
    daggerCompiler(file)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/ScopedBinding_Factory");
            });
  }

  @Test
  public void testScopedMetadataWithCustomScope() throws Exception {
    Source customScope =
        CompilerTests.javaSource(
            "test.CustomScope",
            "package test;",
            "",
            "import javax.inject.Scope;",
            "",
            "@Scope",
            "@interface CustomScope {",
            "  String value();",
            "}");

    Source customAnnotation =
        CompilerTests.javaSource(
            "test.CustomAnnotation",
            "package test;",
            "",
            "@interface CustomAnnotation {",
            "  String value();",
            "}");

    Source scopedBinding =
        CompilerTests.javaSource(
            "test.ScopedBinding",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Singleton;",
            "",
            "@CustomAnnotation(\"someValue\")",
            "@CustomScope(\"someOtherValue\")",
            "class ScopedBinding {",
            "  @Inject",
            "  ScopedBinding() {}",
            "}");
    daggerCompiler(scopedBinding, customScope, customAnnotation)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/ScopedBinding_Factory");
            });
  }

  @Test
  public void testQualifierMetadata() throws Exception {
    Source someBinding =
        CompilerTests.javaSource(
            "test.SomeBinding",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Singleton;",
            "",
            "@NonQualifier",
            "@MisplacedQualifier",
            "class SomeBinding {",
            "  @NonQualifier @FieldQualifier @Inject String injectField;",
            "  @NonQualifier @MisplacedQualifier String nonDaggerField;",
            "",
            "  @NonQualifier",
            "  @Inject",
            "  SomeBinding(@NonQualifier @ConstructorParameterQualifier Double d) {}",
            "",
            "  @NonQualifier",
            "  @MisplacedQualifier",
            "  SomeBinding(@NonQualifier @MisplacedQualifier Double d, int i) {}",
            "",
            "  @NonQualifier",
            "  @MisplacedQualifier",
            "  @Inject",
            "  void injectMethod(@NonQualifier @MethodParameterQualifier Float f) {}",
            "",
            "  @NonQualifier",
            "  @MisplacedQualifier",
            "  void nonDaggerMethod(@NonQualifier @MisplacedQualifier Float f) {}",
            "}");
    Source fieldQualifier =
        CompilerTests.javaSource(
            "test.FieldQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FieldQualifier {}");
    Source constructorParameterQualifier =
        CompilerTests.javaSource(
            "test.ConstructorParameterQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface ConstructorParameterQualifier {}");
    Source methodParameterQualifier =
        CompilerTests.javaSource(
            "test.MethodParameterQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface MethodParameterQualifier {}");
    Source misplacedQualifier =
        CompilerTests.javaSource(
            "test.MisplacedQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface MisplacedQualifier {}");
    Source nonQualifier =
        CompilerTests.javaSource(
            "test.NonQualifier",
            "package test;",
            "",
            "@interface NonQualifier {}");
    daggerCompiler(
            someBinding,
            fieldQualifier,
            constructorParameterQualifier,
            methodParameterQualifier,
            misplacedQualifier,
            nonQualifier)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/SomeBinding_Factory");
              assertSourceMatchesGolden(subject, "test/SomeBinding_MembersInjector");
            });
  }

  @Test
  public void testComplexQualifierMetadata() throws Exception {
    Source someBinding =
        CompilerTests.javaSource(
            "test.SomeBinding",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Inject;",
            "",
            "class SomeBinding {",
            "  @QualifierWithValue(1) @Inject String injectField;",
            "",
            "  @Inject",
            "  SomeBinding(",
            "      @pkg1.SameNameQualifier String str1,",
            "      @pkg2.SameNameQualifier String str2) {}",
            "",
            "  @Inject",
            "  void injectMethod(@test.Outer.NestedQualifier Float f) {}",
            "}");
    Source qualifierWithValue =
        CompilerTests.javaSource(
            "test.QualifierWithValue",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface QualifierWithValue {",
            "  int value();",
            "}");
    Source pkg1SameNameQualifier =
        CompilerTests.javaSource(
            "pkg1.SameNameQualifier",
            "package pkg1;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "public @interface SameNameQualifier {}");
    Source pkg2SameNameQualifier =
        CompilerTests.javaSource(
            "pkg2.SameNameQualifier",
            "package pkg2;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "public @interface SameNameQualifier {}");
    Source nestedQualifier =
        CompilerTests.javaSource(
            "test.Outer",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "interface Outer {",
            "  @Qualifier",
            "  @interface NestedQualifier {}",
            "}");
    daggerCompiler(
            someBinding,
            qualifierWithValue,
            pkg1SameNameQualifier,
            pkg2SameNameQualifier,
            nestedQualifier)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/SomeBinding_Factory");
              assertSourceMatchesGolden(subject, "test/SomeBinding_MembersInjector");
            });
  }

  @Test
  public void testBaseClassQualifierMetadata() throws Exception {
    Source foo =
        CompilerTests.javaSource(
            "test.Foo",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Singleton;",
            "",
            "class Foo extends FooBase {",
            "  @FooFieldQualifier @Inject String injectField;",
            "",
            "  @Inject",
            "  Foo(@FooConstructorQualifier int i) { super(i); }",
            "",
            "  @Inject",
            "  void injectMethod(@FooMethodQualifier float f) {}",
            "}");
    Source fooFieldQualifier =
        CompilerTests.javaSource(
            "test.FooFieldQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooFieldQualifier {}");
    Source fooConstructorQualifier =
        CompilerTests.javaSource(
            "test.FooConstructorQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooConstructorQualifier {}");
    Source fooMethodQualifier =
        CompilerTests.javaSource(
            "test.FooMethodQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooMethodQualifier {}");
    Source fooBase =
        CompilerTests.javaSource(
            "test.FooBase",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "import javax.inject.Singleton;",
            "",
            "class FooBase {",
            "  @FooBaseFieldQualifier @Inject String injectField;",
            "",
            "  @Inject",
            "  FooBase(@FooBaseConstructorQualifier int i) {}",
            "",
            "  @Inject",
            "  void injectMethod(@FooBaseMethodQualifier float f) {}",
            "}");
    Source fooBaseFieldQualifier =
        CompilerTests.javaSource(
            "test.FooBaseFieldQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooBaseFieldQualifier {}");
    Source fooBaseConstructorQualifier =
        CompilerTests.javaSource(
            "test.FooBaseConstructorQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooBaseConstructorQualifier {}");
    Source fooBaseMethodQualifier =
        CompilerTests.javaSource(
            "test.FooBaseMethodQualifier",
            "package test;",
            "",
            "import javax.inject.Qualifier;",
            "",
            "@Qualifier",
            "@interface FooBaseMethodQualifier {}");
    daggerCompiler(
            foo,
            fooBase,
            fooFieldQualifier,
            fooConstructorQualifier,
            fooMethodQualifier,
            fooBaseFieldQualifier,
            fooBaseConstructorQualifier,
            fooBaseMethodQualifier)
        .compile(
            subject -> {
              subject.hasErrorCount(0);
              assertSourceMatchesGolden(subject, "test/Foo_Factory");
              assertSourceMatchesGolden(subject, "test/Foo_MembersInjector");
              assertSourceMatchesGolden(subject, "test/FooBase_Factory");
              assertSourceMatchesGolden(subject, "test/FooBase_MembersInjector");
            });
  }

  @Test
  public void starProjectedPublicApiTypes() {
    Source publicBound =
        CompilerTests.javaSource(
            "test.PublicBound", "package test;", "", "public interface PublicBound {}");
    Source pkgPrivateBound =
        CompilerTests.javaSource(
            "test.PkgPrivateBound", "package test;", "", "interface PkgPrivateBound {}");
    Source publicBounded =
        CompilerTests.javaSource(
            "test.PublicBounded",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class PublicBounded<T extends PublicBound> {",
            "  @Inject PublicBounded(T t) {}",
            "}");
    Source recursiveNode =
        CompilerTests.javaSource(
            "test.RecursiveNode",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class RecursiveNode<T extends RecursiveNode<T>> {",
            "  @Inject RecursiveNode() {}",
            "}");
    Source pkgPrivateBounded =
        CompilerTests.javaSource(
            "test.PkgPrivateBounded",
            "package test;",
            "",
            "import javax.inject.Inject;",
            "",
            "public class PkgPrivateBounded<T extends PkgPrivateBound> {",
            "  @Inject PkgPrivateBounded() {}",
            "}");
    Source outer =
        CompilerTests.javaSource(
            "test.Outer",
            "package test;",
            "",
            "public class Outer<T> {",
            "  public class Inner {}",
            "}");
    Source consumer =
        CompilerTests.javaSource(
            "test.Consumer",
            "package test;",
            "",
            "import java.util.List;",
            "import javax.inject.Inject;",
            "",
            "public class Consumer {",
            "  @Inject Consumer(",
            "      Outer<String>.Inner inner,",
            "      List<String> list,",
            "      PublicBounded<PublicBound> bounded,",
            "      RecursiveNode<?> node,",
            "      PkgPrivateBounded<?> pkgBounded) {}",
            "}");
    daggerCompiler(
            publicBound,
            pkgPrivateBound,
            publicBounded,
            recursiveNode,
            pkgPrivateBounded,
            outer,
            consumer)
        .compile(subject -> {
          subject.hasErrorCount(0);
          assertSourceMatchesGolden(subject, "test/PublicBounded_Factory");
          assertSourceMatchesGolden(subject, "test/RecursiveNode_Factory");
          assertSourceMatchesGolden(subject, "test/PkgPrivateBounded_Factory");
          assertSourceMatchesGolden(subject, "test/Consumer_Factory");
        });
  }

  private void assertSourceMatchesGolden(CompilationResultSubject subject, String goldenName) {
    Source source = goldenFileRule.goldenSource(goldenName);
    subject.generatedSource(source);
  }
}
