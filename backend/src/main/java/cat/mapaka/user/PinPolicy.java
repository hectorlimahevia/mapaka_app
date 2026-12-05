package cat.mapaka.user;

import cat.mapaka.common.DomainException;
import org.springframework.http.HttpStatus;

import java.util.Set;

/** PINs massa fàcils d'endevinar. Només s'aplica en DEFINIR un PIN — mai en iniciar sessió,
 * perquè els comptes que ja en tinguin un de dèbil continuïn entrant. */
public final class PinPolicy {

    private static final Set<String> SEQUENCES = Set.of(
            "0123", "1234", "2345", "3456", "4567", "5678", "6789",
            "9876", "8765", "7654", "6543", "5432", "4321", "3210");

    private PinPolicy() {
    }

    public static boolean isWeak(String pin) {
        boolean singleDigit = pin.chars().distinct().count() == 1;
        return singleDigit || SEQUENCES.contains(pin);
    }

    public static void requireStrong(String pin) {
        if (isWeak(pin)) {
            throw new DomainException("WEAK_PIN", HttpStatus.BAD_REQUEST,
                    "Aquest PIN és massa fàcil: evita dígits repetits i seqüències");
        }
    }
}
