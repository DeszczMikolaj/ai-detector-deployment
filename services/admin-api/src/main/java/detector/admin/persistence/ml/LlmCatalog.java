package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Generator z lustra wag w S3 (ADR-0014). */
@Entity
@Table(schema = "ml", name = "llm_catalog")
public class LlmCatalog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Short id;

    @Column(name = "family")
    private String family;

    @Column(name = "version")
    private String version;

    @Column(name = "quantization")
    private String quantization;

    @Column(name = "runtime")
    private String runtime;

    @Column(name = "s3_uri")
    private String s3Uri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256")
    private String sha256;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(name = "license")
    private String license;

    @Column(name = "hf_repo")
    private String hfRepo;

    @Column(name = "hf_revision")
    private String hfRevision;

    @Column(name = "active")
    private Boolean active;

    @Column(name = "added_at")
    private Instant addedAt;

    @Column(name = "added_by")
    private Long addedBy;

    /** Dla JPA. */
    protected LlmCatalog() {
    }

    public LlmCatalog(String family, String version, String quantization, String runtime, String s3Uri, String sha256, Long sizeBytes, String license) {
        this.family = family;
        this.version = version;
        this.quantization = quantization;
        this.runtime = runtime;
        this.s3Uri = s3Uri;
        this.sha256 = sha256;
        this.sizeBytes = sizeBytes;
        this.license = license;
        this.active = Boolean.TRUE;
        this.addedAt = Instant.now();
    }

    public Short getId() {
        return id;
    }

    public String getFamily() {
        return family;
    }

    public String getVersion() {
        return version;
    }

    public String getQuantization() {
        return quantization;
    }

    public String getRuntime() {
        return runtime;
    }

    public String getS3Uri() {
        return s3Uri;
    }

    public String getSha256() {
        return sha256;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public String getLicense() {
        return license;
    }

    public String getHfRepo() {
        return hfRepo;
    }

    public String getHfRevision() {
        return hfRevision;
    }

    public Boolean getActive() {
        return active;
    }

    public Instant getAddedAt() {
        return addedAt;
    }

    public Long getAddedBy() {
        return addedBy;
    }
}
