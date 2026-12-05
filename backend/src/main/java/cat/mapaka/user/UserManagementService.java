package cat.mapaka.user;

import cat.mapaka.auth.PinVerifier;
import cat.mapaka.child.ChildProfile;
import cat.mapaka.child.ChildProfileRepository;
import cat.mapaka.common.DomainException;
import cat.mapaka.security.AuthenticatedUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class UserManagementService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    private final PinVerifier pinVerifier;

    private final ChildProfileRepository childProfileRepository;

    public UserManagementService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            PinVerifier pinVerifier,
            ChildProfileRepository childProfileRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.pinVerifier = pinVerifier;
        this.childProfileRepository = childProfileRepository;
    }

    /** Un PARENT pot resetejar el PIN de qualsevol membre (CHILD o un altre PARENT) de la
     * seva pròpia família (Prompt 6). */
    @Transactional
    public void resetPin(UUID targetUserId, String newPin, AuthenticatedUser actingUser) {
        User target = userRepository.findByIdFetchFamily(targetUserId)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Usuari no trobat"));
        if (!target.getFamily().getId().equals(actingUser.familyId())) {
            throw new DomainException("ACCESS_DENIED", HttpStatus.FORBIDDEN, "No pots gestionar un usuari d'una altra família");
        }
        PinPolicy.requireStrong(newPin);
        target.setPasswordHash(passwordEncoder.encode(newPin));
        // Si el membre estava bloquejat, un PIN nou li ha de permetre entrar ja.
        PinVerifier.clearFailures(target);
        userRepository.save(target);
    }

    /** Autoservei: qualsevol usuari (PARENT o CHILD) pot canviar el seu propi PIN si
     * coneix l'actual — a diferència de resetPin(), aquí no cal ser PARENT perquè només
     * afecta el propi compte i exigeix demostrar que ja el coneixes. */
    @Transactional(noRollbackFor = DomainException.class)
    public void changeOwnPin(UUID userId, String oldPin, String newPin) {
        User user = userRepository.findByIdForPinCheck(userId)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Usuari no trobat"));
        if (!pinVerifier.verify(user, oldPin)) {
            throw new DomainException("INVALID_CURRENT_PIN", HttpStatus.BAD_REQUEST, "El PIN actual no és correcte");
        }
        PinPolicy.requireStrong(newPin);
        user.setPasswordHash(passwordEncoder.encode(newPin));
        userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public BiometricStatusResponse biometricStatus(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Usuari no trobat"));
        ChildProfile child = user.getRole() == UserRole.CHILD
                ? childProfileRepository.findByUserId(userId).orElse(null)
                : null;
        return new BiometricStatusResponse(
                isBiometricAllowed(user),
                user.isBiometricEnabled(),
                user.getUsername(),
                child != null ? child.getDisplayName() : user.getDisplayName());
    }

    /** Activar o desactivar la biometria demana el PIN actual (amb el mateix bloqueig que el
     * login). Un CHILD només la pot activar si un PARENT ho ha permès. */
    @Transactional(noRollbackFor = DomainException.class)
    public void updateBiometric(UUID userId, boolean enabled, String pin) {
        User user = userRepository.findByIdForPinCheck(userId)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Usuari no trobat"));
        if (enabled && !isBiometricAllowed(user)) {
            throw new DomainException("BIOMETRIC_NOT_ALLOWED", HttpStatus.FORBIDDEN,
                    "Un adult ha de permetre l'empremta per a aquest perfil");
        }
        if (!pinVerifier.verify(user, pin)) {
            throw new DomainException("INVALID_CURRENT_PIN", HttpStatus.BAD_REQUEST, "El PIN actual no és correcte");
        }
        user.setBiometricEnabled(enabled);
        userRepository.save(user);
    }

    private boolean isBiometricAllowed(User user) {
        return user.getRole() == UserRole.PARENT
                || childProfileRepository.findByUserId(user.getId())
                        .map(ChildProfile::isBiometricAllowed)
                        .orElse(false);
    }

    /** Cada usuari (PARENT o CHILD) només pot canviar el seu propi idioma (Prompt 5, i18n). */
    @Transactional
    public void updateLocale(UUID targetUserId, String locale, AuthenticatedUser actingUser) {
        if (!targetUserId.equals(actingUser.userId())) {
            throw new DomainException("ACCESS_DENIED", HttpStatus.FORBIDDEN, "Només pots canviar el teu propi idioma");
        }
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new DomainException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Usuari no trobat"));
        target.setLocale(locale);
        userRepository.save(target);
    }
}
