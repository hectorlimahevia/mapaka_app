package cat.mapaka.auth;

import cat.mapaka.common.DomainException;
import org.springframework.http.HttpStatus;

/** Massa intents fallits de PIN: el compte queda bloquejat temporalment (423 Locked). */
public class AccountLockedException extends DomainException {

    private final long minutesLeft;

    public AccountLockedException(long minutesLeft) {
        super("ACCOUNT_LOCKED", HttpStatus.LOCKED,
                "Massa intents. Torna-ho a provar d'aquí a " + minutesLeft + " minuts.");
        this.minutesLeft = minutesLeft;
    }

    public long minutesLeft() {
        return minutesLeft;
    }
}
