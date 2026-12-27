package cat.mapaka;

import cat.mapaka.task.CreateTaskRequest;
import cat.mapaka.task.RecurrenceType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreateTaskRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private List<String> invalidFields(int points, int penaltyPoints, List<UUID> childIds) {
        var request = new CreateTaskRequest("Fer el llit", null, null, true, RecurrenceType.DAILY, points, penaltyPoints, childIds);
        return validator.validate(request).stream().map(v -> v.getPropertyPath().toString()).toList();
    }

    @Test
    void needsAtLeastOnePointAndOneChild_penaltyIsOptional() {
        List<UUID> child = List.of(UUID.randomUUID());
        assertThat(invalidFields(1, 0, child)).isEmpty();
        assertThat(invalidFields(0, 0, child)).containsExactly("points");
        assertThat(invalidFields(1, -1, child)).containsExactly("penaltyPoints");
        assertThat(invalidFields(1, 0, List.of())).containsExactly("childIds");
        assertThat(invalidFields(1, 0, null)).containsExactly("childIds");
    }
}
