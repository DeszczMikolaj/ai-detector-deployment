package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tekst próbki znormalizowany według contracts/text/normalization.v1.md. */
@Entity
@Table(schema = "core", name = "sample_text")
public class SampleText {

    @Id
    @Column(name = "sample_id")
    private Long sampleId;

    @Column(name = "raw_text")
    private String rawText;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "text_sha256")
    private String textSha256;

    @Column(name = "char_count")
    private Integer charCount;

    /** Dla JPA. */
    protected SampleText() {
    }

    public SampleText(Long sampleId, String rawText, String textSha256, Integer charCount) {
        this.sampleId = sampleId;
        this.rawText = rawText;
        this.textSha256 = textSha256;
        this.charCount = charCount;
    }

    public Long getSampleId() {
        return sampleId;
    }

    public String getRawText() {
        return rawText;
    }

    public String getTextSha256() {
        return textSha256;
    }

    public Integer getCharCount() {
        return charCount;
    }
}
