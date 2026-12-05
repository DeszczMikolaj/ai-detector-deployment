package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Wersja schematu cech: nazwy w kolejności wektora (D1). */
@Entity
@Table(schema = "core", name = "feature_schema")
public class FeatureSchema {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Short id;

    @Column(name = "version")
    private String version;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "feature_names")
    private String[] featureNames;

    @Column(name = "feature_count")
    private Short featureCount;

    @Column(name = "spacy_model")
    private String spacyModel;

    /** Dla JPA. */
    protected FeatureSchema() {
    }

    public FeatureSchema(String version, String[] featureNames, Short featureCount, String spacyModel) {
        this.version = version;
        this.featureNames = featureNames;
        this.featureCount = featureCount;
        this.spacyModel = spacyModel;
    }

    public Short getId() {
        return id;
    }

    public String getVersion() {
        return version;
    }

    public String[] getFeatureNames() {
        return featureNames;
    }

    public Short getFeatureCount() {
        return featureCount;
    }

    public String getSpacyModel() {
        return spacyModel;
    }
}
