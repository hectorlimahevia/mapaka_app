package cat.mapaka.user;

import jakarta.validation.constraints.NotBlank;

public record UpdateBiometricRequest(boolean enabled, @NotBlank String pin) {
}
