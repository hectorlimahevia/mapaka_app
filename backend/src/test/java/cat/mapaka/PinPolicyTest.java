package cat.mapaka;

import cat.mapaka.user.PinPolicy;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PinPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "0000", "1111", "2222", "3333", "4444", "5555", "6666", "7777", "8888", "9999",
            "0123", "1234", "2345", "3456", "4567", "5678", "6789",
            "9876", "8765", "7654", "6543", "5432", "4321", "3210"})
    void repeatedDigitsAndSequences_areWeak(String pin) {
        assertThat(PinPolicy.isWeak(pin)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"4826", "1112", "1235", "2468", "0909", "7890", "2109"})
    void otherPins_areAccepted(String pin) {
        assertThat(PinPolicy.isWeak(pin)).isFalse();
    }
}
