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

package dagger.internal.codegen;

import androidx.room3.compiler.processing.util.Source;
import com.google.common.collect.ImmutableList;
import dagger.testing.compile.CompilerTests;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

@RunWith(Parameterized.class)
public class MissingBindingSuggestionsTest {
  @Parameters(name = "{0}")
  public static ImmutableList<Object[]> parameters() {
    return CompilerMode.TEST_PARAMETERS;
  }

  private final CompilerMode compilerMode;

  public MissingBindingSuggestionsTest(CompilerMode compilerMode) {
    this.compilerMode = compilerMode;
  }

  // A convenience method to avoid writing imports in every file.
  private static Source javaSource(String className, String... content) {
    return CompilerTests.javaSource(
        className,
        String.format("package %s;", className.substring(0, className.lastIndexOf("."))),
        "",
        "import dagger.Binds;",
        "import dagger.BindsOptionalOf;",
        "import dagger.Component;",
        "import dagger.Module;",
        "import dagger.Provides;",
        "import dagger.Subcomponent;",
        "import dagger.multibindings.IntoSet;",
        "import dagger.multibindings.Multibinds;",
        "import javax.inject.Inject;",
        "import javax.inject.Named;",
        "import java.util.Optional;",
        "import java.util.Set;",
        "",
        String.join("\n", content));
  }

  @Test public void suggestsBindingInSeparateComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child1 child1();",
            "  Child2 child2();",
            "}");
    Source child1 =
        javaSource(
            "test.Child1",
            "@Subcomponent",
            "interface Child1 {",
            "  Foo getFoo();",
            "}");
    Source child2 =
        javaSource(
            "test.Child2",
            "@Subcomponent(modules = Child2Module.class)",
            "interface Child2 {",
            "  Bar getBar();",
            "}");
    Source child2Module =
        javaSource(
            "test.Child2Module",
            "@Module",
            "interface Child2Module {",
            "  @Provides static Bar provideBar() { return null; }",
            "}");
    Source foo = javaSource("test.Foo", "class Foo { @Inject Foo(Bar bar) {} }");
    Source bar = javaSource("test.Bar", "interface Bar {}");

    CompilerTests.daggerCompiler(parent, child1, child2, foo, bar, child2Module)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Child1] Foo(bar)",
                      "    Foo is requested at",
                      "        [Child1] Child1.getFoo() [Parent → Child1]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child2] Child2Module.provideBar()"));
            });
  }

  @Test public void suggestsBindingInNestedSubcomponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child1 child1();",
            "  Child2 child2();",
            "}");
    Source child1 =
        javaSource(
            "test.Child1",
            "@Subcomponent",
            "interface Child1 {",
            "  Foo getFoo();",
            "}");
    Source child2 =
        javaSource(
            "test.Child2",
            "@Subcomponent()",
            "interface Child2 {",
            "  GrandChild grandChild();",
            "}");
    Source grandChild =
        javaSource(
            "test.GrandChild",
            "@Subcomponent(modules = {GrandChildModule.class})",
            "interface GrandChild {",
            "  Bar getBar();",
            "}");
    Source grandChildModule =
        javaSource(
            "test.GrandChildModule",
            "@Module",
            "final class GrandChildModule {",
            "  @Provides Bar provideBar() {return null;}",
            "}");
    Source foo = javaSource("test.Foo", "class Foo { @Inject Foo(Bar bar) {} }");
    Source bar = javaSource("test.Bar", "interface Bar {}");

    CompilerTests.daggerCompiler(parent, child1, child2, grandChild, foo, bar, grandChildModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Child1] Foo(bar)",
                      "    Foo is requested at",
                      "        [Child1] Child1.getFoo() [Parent → Child1]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [GrandChild] GrandChildModule.provideBar()"));
            });
  }

  @Test
  public void missingBindingInParentComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Foo foo();",
            "  Bar bar();",
            "  Child child();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules=ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "  Baz baz();",
            "}");
    Source childModule =
        javaSource(
        "test.ChildModule",
        "@Module",
        "final class ChildModule {",
        "  @Provides Baz provideBaz() {return new Baz();}",
        "}");
    Source foo = javaSource("test.Foo", "class Foo { @Inject Foo(Bar bar) {} }");
    Source bar = javaSource("test.Bar", "class Bar { @Inject Bar(Baz baz) {} }");
    Source baz = javaSource("test.Baz", "interface Baz {}");

    CompilerTests.daggerCompiler(parent, child, foo, bar, baz, childModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      String.join(
                          "\n",
                          "Baz cannot be provided without an @Provides-annotated method.",
                          "",
                          "    Baz is injected at",
                          "        [Parent] Bar(baz)",
                          "    Bar is requested at",
                          "        [Parent] Parent.bar()",
                          "The following other entry points also depend on it:",
                          "    Parent.foo()",
                          "",
                          "Note: Baz is provided in the following other components:",
                          "    [Child] ChildModule.provideBaz()"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void missingBindingInSiblingComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Foo foo();",
            "  Bar bar();",
            "  Child1 child1();",
            "  Child2 child2();",
            "}");
    Source child1 =
        javaSource(
            "test.Child1",
            "import dagger.Subcomponent;",
            "",
            "@Subcomponent",
            "interface Child1 {",
            "  Foo foo();",
            "  Baz baz();",
            "}");
    Source child2 =
        javaSource(
            "test.Child2",
            "@Subcomponent(modules = Child2Module.class)",
            "interface Child2 {",
            "  Foo foo();",
            "  Baz baz();",
            "}");
    Source child2Module =
        javaSource(
        "test.Child2Module",
        "@Module",
        "final class Child2Module {",
        "  @Provides Baz provideBaz() {return new Baz();}",
        "}");
    Source foo = javaSource("test.Foo", "class Foo { @Inject Foo(Bar bar) {} }");
    Source bar = javaSource("test.Bar", "class Bar { @Inject Bar(Baz baz) {} }");
    Source baz = javaSource("test.Baz", "interface Baz {}");

    CompilerTests.daggerCompiler(parent, child1, child2, foo, bar, baz, child2Module)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                      String.join(
                          "\n",
                          "Baz cannot be provided without an @Provides-annotated method.",
                          "",
                          "    Baz is injected at",
                          "        [Parent] Bar(baz)",
                          "    Bar is requested at",
                          "        [Parent] Parent.bar()",
                          "The following other entry points also depend on it:",
                          "    Parent.foo()",
                          "    Child1.foo() [Parent → Child1]",
                          "    Child1.baz() [Parent → Child1]",
                          "",
                          "Note: Baz is provided in the following other components:",
                          "    [Child2] Child2Module.provideBaz()"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void barRequestedAtWrongComponent_noMultibindings_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Bar provideBar() { return (Bar) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");

    CompilerTests.daggerCompiler(parent, parentModule, child, foo, bar, childModule)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar()"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_directMultibindings_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar, Set<X> setX) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Bar provideBar() { return (Bar) null; }",
            "",
            "  @Provides",
            "  @IntoSet",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, child, foo, bar, x, parentModule, childModule)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar, …)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar()"));

              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Set<test.X> cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Set<test.X> is injected at",
                      "        [Parent] ParentModule.provideFoo(…, setX)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Set<test.X> is provided in the following other components:",
                      "    [Child] Dagger-generated binding for Set<test.X>"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_transitiveMultibindingsResolveBarFirst_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Bar bar();",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Bar provideBar(Set<X> setX) { return (Bar) null; }",
            "",
            "  @Provides",
            "  @IntoSet",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, child, foo, bar, x, parentModule, childModule)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar(…)"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_transitiveMultibindingsResolveFooFirst_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Bar provideBar(Set<X> setX) { return (Bar) null; }",
            "",
            "  @Provides",
            "  @IntoSet",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, child, foo, bar, x, parentModule, childModule)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar(…)"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_directOptional_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar, Optional<X> optionalX) { return (Foo) null; }",
            "",
            "  @BindsOptionalOf",
            "  X optionalX();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Bar provideBar() { return (Bar) null; }",
            "",
            "  @Provides",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, child, foo, bar, x, parentModule, childModule)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar, …)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar()"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_transitiveOptionalResolveBarFirst_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Bar bar();",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @BindsOptionalOf",
            "  X optionalX();",
            "",
            "  @Provides",
            "  static Bar provideBar(Optional<X> optionalX) { return (Bar) null; }",
            "",
            "  @Provides",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, parentModule, child, childModule, foo, bar, x)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar(…)"));
            });
  }

  @Test
  public void barRequestedAtWrongComponent_transitiveOptionalResolveFooFirst_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Bar bar) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @BindsOptionalOf",
            "  X optionalX();",
            "",
            "  @Provides",
            "  static Bar provideBar(Optional<X> optionalX) { return (Bar) null; }",
            "",
            "  @Provides",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, parentModule, child, childModule, foo, bar, x)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Bar cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Bar is injected at",
                      "        [Parent] ParentModule.provideFoo(bar)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]",
                      "",
                      "Note: Bar is provided in the following other components:",
                      "    [Child] ChildModule.provideBar(…)"));
            });
  }

  @Test
  public void bindsOptionalInWrongComponent_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Foo provideFoo(Optional<X> optionalX) { return (Foo) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo foo();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @BindsOptionalOf",
            "  X optionalX();",
            "",
            "  @Provides",
            "  static X provideX() { return (X) null; }",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source x = javaSource("test.X", "interface X {}");

    CompilerTests.daggerCompiler(parent, parentModule, child, childModule, foo, x)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Optional<test.X> cannot be provided without an @Inject constructor or an "
                          + "@Provides-annotated method.",
                      "",
                      // TODO(b/324134715): There should be a suggestion that the binding exists in
                      // the Child component here.
                      "    Optional<test.X> is injected at",
                      "        [Parent] ParentModule.provideFoo(optionalX)",
                      "    Foo is requested at",
                      "        [Child] Child.foo() [Parent → Child]"));
            });
  }

  @Test
  public void bindsMissingBinding_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Bar provideBar(Baz baz) { return (Bar) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo1 foo1();",
            "  Foo2 foo2();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  static Qux provideQux() { return (Qux) null; }",
            "}");
    Source foo1 = javaSource("test.Foo1", "class Foo1 { @Inject Foo1(Bar bar) {} }");
    Source foo2 = javaSource("test.Foo2", "class Foo2 { @Inject Foo2(Baz baz) {} }");
    Source baz = javaSource("test.Baz", "class Baz { @Inject Baz(Qux qux) {} }");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source qux = javaSource("test.Qux", "interface Qux {}");

    CompilerTests.daggerCompiler(
        parent, parentModule, child, childModule, foo1, foo2, bar, baz, qux)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Qux cannot be provided without an @Provides-annotated method.",
                      "",
                      "    Qux is injected at",
                      "        [Parent] Baz(qux)",
                      "    Baz is injected at",
                      "        [Parent] ParentModule.provideBar(baz)",
                      "    Bar is injected at",
                      "        [Child] Foo1(bar)",
                      "    Foo1 is requested at",
                      "        [Child] Child.foo1() [Parent → Child]",
                      "",
                      "Note: Qux is provided in the following other components:",
                      "    [Child] ChildModule.provideQux()"));
            });
  }

  @Test
  public void bindsMissingOptionalBinding_fails() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component(modules = ParentModule.class)",
            "interface Parent {",
            "  Child child();",
            "}");
    Source parentModule =
        javaSource(
            "test.ParentModule",
            "@Module",
            "interface ParentModule {",
            "  @Provides",
            "  static Bar provideBar(Baz baz) { return (Bar) null; }",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {",
            "  Foo1 foo1();",
            "  Foo2 foo2();",
            "}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @BindsOptionalOf",
            "  Qux optionalQux();",
            "",
            "  @Provides",
            "  static Qux provideQux() { return (Qux) null; }",
            "}");
    Source foo1 = javaSource("test.Foo1", "class Foo1 { @Inject Foo1(Bar bar) {} }");
    Source foo2 = javaSource("test.Foo2", "class Foo2 { @Inject Foo2(Baz baz) {} }");
    Source baz = javaSource("test.Baz", "class Baz { @Inject Baz(Optional<Qux> optionalQux) {} }");
    Source bar = javaSource("test.Bar", "interface Bar {}");
    Source qux = javaSource("test.Qux", "interface Qux {}");

    CompilerTests
        .daggerCompiler(parent, parentModule, child, childModule, foo1, foo2, bar, baz, qux)
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject.hasErrorContaining(
                  String.join(
                      "\n",
                      "Optional<Qux> cannot be provided without an @Inject constructor or an "
                          + "@Provides-annotated method.",
                      "",
                      "    Optional<Qux> is injected at",
                      "        [Parent] Baz(optionalQux)",
                      "    Baz is injected at",
                      "        [Parent] ParentModule.provideBar(baz)",
                      "    Bar is injected at",
                      "        [Child] Foo1(bar)",
                      "    Foo1 is requested at",
                      "        [Child] Child.foo1() [Parent → Child]",
                      "",
                      "Note: Optional<Qux> is provided in the following other components:",
                      "    [Child] Dagger-generated binding for Optional<Qux>"));
            });
  }

  @Test
  public void suggestsEmptyMultibindsInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  Set<String> strings();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Multibinds",
            "  Set<String> strings();",
            "}");

    CompilerTests.daggerCompiler(parent, child, childModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "Set<String> cannot be provided without an @Provides-annotated method.",
                          "",
                          "    Set<String> is requested at",
                          "        [Parent] Parent.strings()",
                          "",
                          "Note: Set<String> is provided in the following other components:",
                          "    [Child] Dagger-generated binding for Set<String>",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsSubcomponentCreatorFromModuleInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  Foo foo();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module(subcomponents = GrandChild.class)",
            "interface ChildModule {}");
    Source grandChild =
        javaSource(
            "test.GrandChild",
            "@Subcomponent",
            "interface GrandChild {",
            "  @Subcomponent.Builder",
            "  interface Builder {",
            "    GrandChild build();",
            "  }",
            "}");
    Source foo = javaSource("test.Foo", "class Foo { @Inject Foo(GrandChild.Builder builder) {} }");

    CompilerTests.daggerCompiler(parent, child, childModule, grandChild, foo)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "GrandChild.Builder cannot be provided without an @Provides-annotated "
                              + "method.",
                          "",
                          "    GrandChild.Builder is injected at",
                          "        [Parent] Foo(builder)",
                          "    Foo is requested at",
                          "        [Parent] Parent.foo()",
                          "",
                          "Note: GrandChild.Builder is provided in the following other components:",
                          "    [Child] Dagger-generated binding for GrandChild.Builder",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void collapsesMultipleUnusedMultibindingContributionsInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  Set<String> strings();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Provides",
            "  @IntoSet",
            "  static String provideFirst() {",
            "    return \"first\";",
            "  }",
            "",
            "  @Provides",
            "  @IntoSet",
            "  static String provideSecond() {",
            "    return \"second\";",
            "  }",
            "}");

    CompilerTests.daggerCompiler(parent, child, childModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "Set<String> cannot be provided without an @Provides-annotated method.",
                          "",
                          "    Set<String> is requested at",
                          "        [Parent] Parent.strings()",
                          "",
                          "Note: Set<String> is provided in the following other components:",
                          "    [Child] Dagger-generated binding for Set<String>",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsBindingInUnreachableSubcomponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  String string();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module(subcomponents = GrandChild.class)",
            "interface ChildModule {}");
    Source grandChild =
        javaSource(
            "test.GrandChild",
            "@Subcomponent(modules = GrandChildModule.class)",
            "interface GrandChild {",
            "  @Subcomponent.Builder",
            "  interface Builder {",
            "    GrandChild build();",
            "  }",
            "}");
    Source grandChildModule =
        javaSource(
            "test.GrandChildModule",
            "@Module",
            "interface GrandChildModule {",
            "  @Provides",
            "  static String provideString() {",
            "    return \"value\";",
            "  }",
            "}");

    CompilerTests.daggerCompiler(parent, child, childModule, grandChild, grandChildModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "String cannot be provided without an @Inject constructor or an "
                              + "@Provides-annotated method.",
                          "",
                          "    String is requested at",
                          "        [Parent] Parent.string()",
                          "",
                          "Note: String is provided in the following other components:",
                          "    [GrandChild] GrandChildModule.provideString()",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsUnusedBindsInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  Foo foo();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Binds",
            "  Foo bindFoo(FooImpl impl);",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");
    Source fooImpl = javaSource("test.FooImpl", "final class FooImpl implements Foo {}");

    CompilerTests.daggerCompiler(parent, child, childModule, foo, fooImpl)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "Foo cannot be provided without an @Provides-annotated method.",
                          "",
                          "    Foo is requested at",
                          "        [Parent] Parent.foo()",
                          "",
                          "Note: Foo is provided in the following other components:",
                          "    [Child] ChildModule.bindFoo(…)",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsUnusedBindingInRepeatedSubcomponentModule() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  String string();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = SharedModule.class)",
            "interface Child {",
            "  GrandChild grandChild();",
            "}");
    Source grandChild =
        javaSource(
            "test.GrandChild",
            "@Subcomponent(modules = SharedModule.class)",
            "interface GrandChild {}");
    Source sharedModule =
        javaSource(
            "test.SharedModule",
            "@Module",
            "interface SharedModule {",
            "  @Provides",
            "  static String provideString() {",
            "    return \"value\";",
            "  }",
            "}");

    CompilerTests.daggerCompiler(parent, child, grandChild, sharedModule)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "String cannot be provided without an @Inject constructor or an "
                              + "@Provides-annotated method.",
                          "",
                          "    String is requested at",
                          "        [Parent] Parent.string()",
                          "",
                          "Note: String is provided in the following other components:",
                          "    [Child] SharedModule.provideString()",
                          "    [GrandChild] SharedModule.provideString()",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsUnusedParameterlessBindsInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  @Named(\"foo\") Foo foo();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @Binds",
            "  Foo bindFoo();",
            "}");
    Source foo =
        javaSource(
            "test.Foo",
            "final class Foo {",
            "  @Inject",
            "  Foo() {}",
            "}");

    CompilerTests.daggerCompiler(parent, child, childModule, foo)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "@Named(\"foo\") Foo cannot be provided without an @Provides-annotated "
                              + "method.",
                          "",
                          "    @Named(\"foo\") Foo is requested at",
                          "        [Parent] Parent.foo()",
                          "",
                          "Note: A similar binding is provided in the following other components:",
                          "    Foo is provided at:",
                          "        [Child] Foo()",
                          "(For Kotlin sources, you may need to use '@JvmSuppressWildcards' or "
                              + "'@JvmWildcard' if you need to explicitly control the wildcards "
                              + "at a particular usage site.)",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }

  @Test
  public void suggestsUnusedBindsOptionalOfInChildComponent() {
    Source parent =
        javaSource(
            "test.Parent",
            "@Component",
            "interface Parent {",
            "  Child child();",
            "  Optional<Foo> optionalFoo();",
            "}");
    Source child =
        javaSource(
            "test.Child",
            "@Subcomponent(modules = ChildModule.class)",
            "interface Child {}");
    Source childModule =
        javaSource(
            "test.ChildModule",
            "@Module",
            "interface ChildModule {",
            "  @BindsOptionalOf",
            "  Foo optionalFoo();",
            "}");
    Source foo = javaSource("test.Foo", "interface Foo {}");

    CompilerTests.daggerCompiler(parent, child, childModule, foo)
        .withProcessingOptions(compilerMode.processorOptions())
        .compile(
            subject -> {
              subject.hasErrorCount(1);
              subject
                  .hasErrorContaining(
                      String.join(
                          "\n",
                          "Optional<Foo> cannot be provided without an @Inject constructor or an "
                              + "@Provides-annotated method.",
                          "",
                          "    Optional<Foo> is requested at",
                          "        [Parent] Parent.optionalFoo()",
                          "",
                          "Note: Optional<Foo> is provided in the following other components:",
                          "    [Child] Dagger-generated binding for Optional<Foo>",
                          "",
                          "======================"))
                  .onSource(parent)
                  .onLineContaining("interface Parent");
            });
  }
}
