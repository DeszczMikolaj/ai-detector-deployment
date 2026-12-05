package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

/** Klucz złożony: próbka i wersja schematu cech. */
@Embeddable
public record SampleFeaturesId(
        @Column(name = "sample_id")
        Long sampleId,
        @Column(name = "feature_schema_id")
        Short featureSchemaId) implements Serializable {
}
