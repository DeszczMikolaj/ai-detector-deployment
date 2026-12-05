package detector.admin.persistence.ml;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Wersja szablonu promptu; niezmienna poza flagą active (tai_app ma UPDATE tylko tej kolumny). */
@Entity
@Table(schema = "ml", name = "prompt_template")
public class PromptTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "name", updatable = false)
    private String name;

    @Column(name = "version", updatable = false)
    private Integer version;

    @Convert(converter = PromptMode.Converter.class)
    @Column(name = "mode", updatable = false)
    private PromptMode mode;

    @Column(name = "template_text", updatable = false)
    private String templateText;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "params", updatable = false)
    private String params;

    @Column(name = "active")
    private Boolean active;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    /** Dla JPA. */
    protected PromptTemplate() {
    }

    public PromptTemplate(String name, Integer version, PromptMode mode, String templateText) {
        this.name = name;
        this.version = version;
        this.mode = mode;
        this.templateText = templateText;
        this.params = "{}";
        this.active = Boolean.TRUE;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Integer getVersion() {
        return version;
    }

    public PromptMode getMode() {
        return mode;
    }

    public String getTemplateText() {
        return templateText;
    }

    public String getParams() {
        return params;
    }

    public Boolean getActive() {
        return active;
    }

    /** Jedyna zmienna kolumna szablonu (tai_app ma UPDATE tylko na active). */
    public void setActive(Boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }
}
