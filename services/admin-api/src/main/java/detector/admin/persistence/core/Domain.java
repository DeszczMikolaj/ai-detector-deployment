package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Domena tekstu. Lista z V8 jest tymczasowa (README admin-api). */
@Entity
@Table(schema = "core", name = "domain")
public class Domain {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "label_pl")
    private String labelPl;

    @Column(name = "active")
    private Boolean active;

    /** Dla JPA. */
    protected Domain() {
    }

    public Domain(String code, String labelPl) {
        this.code = code;
        this.labelPl = labelPl;
        this.active = Boolean.TRUE;
    }

    public String getCode() {
        return code;
    }

    public String getLabelPl() {
        return labelPl;
    }

    public Boolean getActive() {
        return active;
    }
}
