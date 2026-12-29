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

package dagger.internal.codegen.binding;

import static dagger.internal.codegen.base.ElementFormatter.elementToString;
import static dagger.internal.codegen.base.Formatter.INDENT;

import androidx.room3.compiler.processing.XElement;
import androidx.room3.compiler.processing.XTypeElement;
import com.google.auto.value.AutoValue;
import com.google.common.collect.ImmutableList;
import dagger.internal.codegen.base.ValidationReport;
import java.util.Optional;

/** A component and the ancestors through which it was reached. */
@AutoValue
public abstract class ComponentAncestry {
  /** Returns the ancestry of a component that wasn't reached through another component. */
  public static ComponentAncestry of(XTypeElement component) {
    return new AutoValue_ComponentAncestry(component, Optional.empty(), Optional.empty());
  }

  /** The type element of the component, or of the module for a module's fictional component. */
  public abstract XTypeElement component();

  abstract Optional<ComponentAncestry> parent();

  /** The component method or module that declares the subcomponent in {@link #parent}. */
  abstract Optional<XElement> declaringElement();

  /**
   * Returns the ancestry of a subcomponent of this component.
   *
   * @param declaringElement the component method that returns the subcomponent or its creator, or
   *     the module that lists the subcomponent in {@link dagger.Module#subcomponents}
   * @throws SubcomponentCycleException if the subcomponent is its own ancestor
   */
  public ComponentAncestry subcomponent(XTypeElement subcomponent, XElement declaringElement) {
    ComponentAncestry ancestry =
        new AutoValue_ComponentAncestry(
            subcomponent, Optional.of(this), Optional.of(declaringElement));
    ImmutableList<ComponentAncestry> ancestors = path();
    if (ancestors.stream().anyMatch(ancestor -> ancestor.component().equals(subcomponent))) {
      throw new SubcomponentCycleException(ancestors.get(0).component(), ancestry.cycleMessage());
    }
    return ancestry;
  }

  /** Returns the ancestries of the outermost ancestor, its subcomponent and so on, down to this. */
  private ImmutableList<ComponentAncestry> path() {
    ImmutableList.Builder<ComponentAncestry> path = ImmutableList.builder();
    parent().ifPresent(parent -> path.addAll(parent.path()));
    return path.add(this).build();
  }

  private String cycleMessage() {
    ImmutableList<ComponentAncestry> path = path();
    StringBuilder message = new StringBuilder();
    message
        .append(path.get(0).component().getQualifiedName())
        .append(" contains a cycle in its subcomponents:");
    for (ComponentAncestry ancestry : path) {
      message.append('\n').append(INDENT).append(ancestry.component().getQualifiedName());
      ancestry
          .declaringElement()
          .ifPresent(element -> message.append(", declared by ").append(elementToString(element)));
    }
    return message.toString();
  }

  /** Thrown when a subcomponent is its own ancestor. */
  public static final class SubcomponentCycleException extends RuntimeException {
    private final ValidationReport report;

    private SubcomponentCycleException(XTypeElement outermostComponent, String message) {
      super(message);
      this.report = ValidationReport.about(outermostComponent).addError(message).build();
    }

    /** Returns a report about the outermost component that explains the cycle. */
    public ValidationReport getReport() {
      return report;
    }
  }
}
