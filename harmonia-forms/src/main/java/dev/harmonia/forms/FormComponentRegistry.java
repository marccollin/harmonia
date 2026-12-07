package dev.harmonia.forms;

import dev.harmonia.api.access.AccessMember;
import dev.harmonia.api.access.AccessResult;
import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.forms.model.FormAttributes;
import dev.harmonia.forms.model.FormOption;
import dev.harmonia.forms.model.ValidationMessage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Direct registry and accessors for the optional, framework-neutral form component library. */
public final class FormComponentRegistry implements ComponentRegistry {
    private static final String ROOT = "META-INF/harmonia/templates/forms/";
    private static final Map<String, String> TEMPLATE_DIGESTS = Map.of(
            "text-input.html", "11150452b9e823ac1642225c6fb3fe34af6295e9d9638a3d54f96b015b9cba2a",
            "textarea.html", "08daf9769f23718b8dcfe5a16964df3ab9174f56a60ed12ebcf4343c174bbe03",
            "select.html", "c976d2c8d794466e5a455257ade343d2048ac5bd54fc3538941b615a9ae38c35",
            "checkbox.html", "134e958b63cb2f694ca07948f406e486cc08cd9ba824a9113eb4961afa699a69",
            "radio.html", "6e8d9010369a0c1598018df046b9c08b0bf53fabe73e9462472c439b3a86c306",
            "file-input.html", "8f6b470171598ca268807033415b93cc7be2cb751c1b8fb7887d2be99603a9c2",
            "submit-button.html", "fc99a56a74d56593a81b4f45bff11e34dc356007f133ca436ecd9628613cccb1",
            "error-display.html", "84b22d57af745991f36d47389ba181aef1da48faa3db2821ff149999c8d5b3b7");
    private static final List<ComponentContract> COMPONENTS = List.of(
            component("form-text-input", TextInput.class, "text-input.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("value", String.class),
                    parameter("attributes", FormAttributes.class))),
            component("form-textarea", Textarea.class, "textarea.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("value", String.class),
                    parameter("attributes", FormAttributes.class))),
            component("form-select", Select.class, "select.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("selectedValue", String.class),
                    parameter("options", List.class), parameter("attributes", FormAttributes.class))),
            component("form-checkbox", Checkbox.class, "checkbox.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("value", String.class),
                    parameter("checked", boolean.class), parameter("attributes", FormAttributes.class))),
            component("form-radio", Radio.class, "radio.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("value", String.class),
                    parameter("checked", boolean.class), parameter("attributes", FormAttributes.class))),
            component("form-file-input", FileInput.class, "file-input.html", parameters(
                    parameter("id", String.class), parameter("name", String.class), parameter("attributes", FormAttributes.class))),
            component("form-submit-button", SubmitButton.class, "submit-button.html", parameters(
                    parameter("label", String.class), parameter("attributes", FormAttributes.class))),
            component("form-error", ErrorDisplay.class, "error-display.html", parameters(
                    parameter("id", String.class), parameter("messages", List.class))));
    private static final List<String> TEMPLATES = COMPONENTS.stream().map(ComponentContract::templatePath).toList();
    private static final ModelAccessorRegistry ACCESSORS = new FormAccessors();

    @Override
    public RegistryVersion version() {
        return new RegistryVersion(1, 0);
    }

    @Override
    public String moduleId() {
        return "dev.harmonia:harmonia-forms";
    }

    @Override
    public List<ComponentContract> components() {
        return COMPONENTS;
    }

    @Override
    public ModelAccessorRegistry accessors() {
        return ACCESSORS;
    }

    @Override
    public List<String> templateResources() {
        return TEMPLATES;
    }

    private static ComponentContract component(String name, Class<?> type, String template, List<ParameterContract> parameters) {
        return new ComponentContract(
                name, type.getName(), ROOT + template, TEMPLATE_DIGESTS.get(template), parameters, List.of(), List.of());
    }

    private static List<ParameterContract> parameters(ParameterContract... parameters) {
        return List.of(parameters);
    }

    private static ParameterContract parameter(String name, Class<?> type) {
        return new ParameterContract(name, type.getName(), true,
                ParameterContract.DefaultKind.NONE, Optional.empty(), Optional.empty());
    }

    private static final class FormAccessors implements ModelAccessorRegistry {
        private final Map<Class<?>, ModelAccessor> values;

        private FormAccessors() {
            Map<Class<?>, ModelAccessor> registered = new LinkedHashMap<>();
            registered.put(FormAttributes.class, new FormAttributesAccessor());
            registered.put(FormOption.class, new FormOptionAccessor());
            registered.put(ValidationMessage.class, new ValidationMessageAccessor());
            values = Map.copyOf(registered);
        }

        @Override
        public Optional<ModelAccessor> find(Class<?> modelType) {
            return Optional.ofNullable(values.get(modelType));
        }
    }

    private abstract static class DirectAccessor<T> implements ModelAccessor {
        private final Class<T> type;
        private final List<AccessMember> members;

        DirectAccessor(Class<T> type, String... names) {
            this.type = type;
            this.members = java.util.stream.IntStream.range(0, names.length)
                    .mapToObj(id -> new AccessMember(id, names[id], AccessMember.Kind.PROPERTY, List.of(), "java.lang.Object"))
                    .toList();
        }

        @Override
        public Class<?> modelType() {
            return type;
        }

        @Override
        public List<AccessMember> members() {
            return members;
        }

        @Override
        public AccessResult invoke(Object target, int memberId, Object[] arguments) {
            return AccessResult.unresolved();
        }

        @Override
        public AccessResult index(Object target, Object index) {
            return AccessResult.unresolved();
        }
    }

    private static final class FormAttributesAccessor extends DirectAccessor<FormAttributes> {
        FormAttributesAccessor() {
            super(FormAttributes.class, "placeholder", "autocomplete", "accept", "required", "disabled", "readOnly", "describedBy", "invalid");
        }

        @Override
        public AccessResult read(Object target, int memberId) {
            FormAttributes value = (FormAttributes) target;
            return switch (memberId) {
                case 0 -> AccessResult.resolved(value.placeholder());
                case 1 -> AccessResult.resolved(value.autocomplete());
                case 2 -> AccessResult.resolved(value.accept());
                case 3 -> AccessResult.resolved(value.required());
                case 4 -> AccessResult.resolved(value.disabled());
                case 5 -> AccessResult.resolved(value.readOnly());
                case 6 -> AccessResult.resolved(value.describedBy());
                case 7 -> AccessResult.resolved(value.invalid());
                default -> AccessResult.unresolved();
            };
        }
    }

    private static final class FormOptionAccessor extends DirectAccessor<FormOption> {
        FormOptionAccessor() {
            super(FormOption.class, "value", "label");
        }

        @Override
        public AccessResult read(Object target, int memberId) {
            FormOption value = (FormOption) target;
            return switch (memberId) {
                case 0 -> AccessResult.resolved(value.value());
                case 1 -> AccessResult.resolved(value.label());
                default -> AccessResult.unresolved();
            };
        }
    }

    private static final class ValidationMessageAccessor extends DirectAccessor<ValidationMessage> {
        ValidationMessageAccessor() {
            super(ValidationMessage.class, "code", "message");
        }

        @Override
        public AccessResult read(Object target, int memberId) {
            ValidationMessage value = (ValidationMessage) target;
            return switch (memberId) {
                case 0 -> AccessResult.resolved(value.code());
                case 1 -> AccessResult.resolved(value.message());
                default -> AccessResult.unresolved();
            };
        }
    }
}
