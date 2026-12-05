package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.io.Serializable;

/** Klucz złożony: próbka i kod kontroli. */
@Embeddable
public record SampleCheckId(
        @Column(name = "sample_id")
        Long sampleId,
        @Enumerated(EnumType.STRING)
        @Column(name = "check_code")
        CheckCode checkCode) implements Serializable {
}
