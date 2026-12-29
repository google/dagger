package test;

import dagger.internal.DaggerGenerated;
import dagger.internal.Preconditions;
import javax.annotation.processing.Generated;

@DaggerGenerated
@Generated(
    value = "dagger.internal.codegen.ComponentProcessor",
    comments = "https://dagger.dev"
)
@SuppressWarnings({
    "unchecked",
    "rawtypes",
    "KotlinInternal",
    "KotlinInternalInJava",
    "cast",
    "deprecation",
    "nullness:initialization.field.uninitialized"
})
final class DaggerSimpleComponent {
  private DaggerSimpleComponent() {
  }

  public static SimpleComponent.Builder builder() {
    return new Builder();
  }

  @DaggerGenerated
  private static final class Builder implements SimpleComponent.Builder {
    private Object object;

    @Override
    public Builder object(Object object) {
      this.object = Preconditions.checkNotNull(object);
      return this;
    }

    @Override
    public SimpleComponent build() {
      Preconditions.checkBuilderRequirement(object, Object.class);
      return new ComponentImpl(object);
    }
  }

  @DaggerGenerated
  private static final class ComponentImpl implements SimpleComponent {
    private final Object object;

    private final ComponentImpl componentImpl = this;

    ComponentImpl(Object objectParam) {
      this.object = objectParam;

    }

    @Override
    public Object object() {
      return object;
    }
  }
}
