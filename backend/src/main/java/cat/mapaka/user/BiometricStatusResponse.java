package cat.mapaka.user;

/** `allowed`: sempre per a un PARENT; per a un CHILD, només si un PARENT ho ha permès.
 * `username` i `displayName` serveixen al dispositiu per recordar de qui és l'empremta. */
public record BiometricStatusResponse(boolean allowed, boolean enabled, String username, String displayName) {
}
