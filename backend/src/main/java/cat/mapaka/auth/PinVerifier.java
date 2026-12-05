package cat.mapaka.auth;

import cat.mapaka.user.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Única porta per comprovar un PIN: compta els errors i bloqueja el compte. Un PIN de 4
 * dígits només té 10.000 combinacions, així que sense això es pot endevinar per força bruta.
 *
 * Qui el crida ha de: (1) ser transaccional amb `noRollbackFor = DomainException.class`, o
 * l'excepció de credencials desfaria el comptador, i (2) haver carregat l'usuari amb un
 * bloqueig d'escriptura, perquè peticions simultànies no comptin el mateix intent dues vegades.
 */
@Component
public class PinVerifier {

    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final PasswordEncoder passwordEncoder;

    public PinVerifier(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    /** True si el PIN és correcte. Llança AccountLockedException si el compte ja està
     * bloquejat o si aquest error és el que el bloqueja. */
    public boolean verify(User user, String pin) {
        Instant now = Instant.now();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw lockedUntil(user.getLockedUntil(), now);
        }
        if (passwordEncoder.matches(pin, user.getPasswordHash())) {
            clearFailures(user);
            return true;
        }
        int attempts = user.getFailedPinAttempts() + 1;
        if (attempts >= MAX_ATTEMPTS) {
            user.setFailedPinAttempts(0);
            user.setLockedUntil(now.plus(LOCK_DURATION));
            throw lockedUntil(user.getLockedUntil(), now);
        }
        user.setFailedPinAttempts(attempts);
        return false;
    }

    /** També en canviar el PIN des d'un altre camí (reset d'un PARENT o recuperació). */
    public static void clearFailures(User user) {
        user.setFailedPinAttempts(0);
        user.setLockedUntil(null);
    }

    private static AccountLockedException lockedUntil(Instant until, Instant now) {
        long minutes = (Duration.between(now, until).toSeconds() + 59) / 60;
        return new AccountLockedException(Math.max(1, minutes));
    }
}
