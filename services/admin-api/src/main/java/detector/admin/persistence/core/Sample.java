package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import org.springframework.data.domain.Persistable;

/** Próbka tekstu (rys. 17, 21). Id pochodzi z sekwencji przed zapisem (SampleRepository.nextId), bo próbka ludzka jest korzeniem swojej grupy: group_id = id. */
@Entity
@Table(schema = "core", name = "sample")
public class Sample implements Persistable<Long> {

    @Id
    @Column(name = "id")
    private Long id;

    @Convert(converter = SampleLabel.Converter.class)
    @Column(name = "label")
    private SampleLabel label;

    @Convert(converter = SampleStatus.Converter.class)
    @Column(name = "status")
    private SampleStatus status;

    @Convert(converter = AcquisitionChannel.Converter.class)
    @Column(name = "acquisition_channel")
    private AcquisitionChannel acquisitionChannel;

    @Column(name = "group_id")
    private Long groupId;

    @Column(name = "split_bucket")
    private Short splitBucket;

    @Column(name = "domain_code")
    private String domainCode;

    @Column(name = "source_ref")
    private String sourceRef;

    @Column(name = "license")
    private String license;

    @Column(name = "note")
    private String note;

    @Column(name = "token_count")
    private Integer tokenCount;

    @Column(name = "token_count_exact")
    private Boolean tokenCountExact;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "rejection_reason")
    private RejectionReason rejectionReason;

    @Column(name = "rejection_comment")
    private String rejectionComment;

    @Transient
    private boolean newEntity = true;

    /** Dla JPA. */
    protected Sample() {
    }

    public Sample(Long id, SampleLabel label, AcquisitionChannel acquisitionChannel, Long groupId, Short splitBucket) {
        this.id = id;
        this.label = label;
        this.acquisitionChannel = acquisitionChannel;
        this.groupId = groupId;
        this.splitBucket = splitBucket;
        this.status = SampleStatus.PENDING;
        this.tokenCountExact = Boolean.FALSE;
        this.createdAt = Instant.now();
    }

    @Override
    public Long getId() {
        return id;
    }

    public SampleLabel getLabel() {
        return label;
    }

    public SampleStatus getStatus() {
        return status;
    }

    public AcquisitionChannel getAcquisitionChannel() {
        return acquisitionChannel;
    }

    public Long getGroupId() {
        return groupId;
    }

    public Short getSplitBucket() {
        return splitBucket;
    }

    public String getDomainCode() {
        return domainCode;
    }

    public String getSourceRef() {
        return sourceRef;
    }

    public String getLicense() {
        return license;
    }

    public String getNote() {
        return note;
    }

    public Integer getTokenCount() {
        return tokenCount;
    }

    public Boolean getTokenCountExact() {
        return tokenCountExact;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public RejectionReason getRejectionReason() {
        return rejectionReason;
    }

    public String getRejectionComment() {
        return rejectionComment;
    }

    /** Opis podany przy przyjęciu próbki (formularz albo import). */
    public void describe(String domainCode, String sourceRef, String license, String note) {
        this.domainCode = domainCode;
        this.sourceRef = sourceRef;
        this.license = license;
        this.note = note;
    }

    /** Szacunek liczby tokenów przy przyjęciu; dokładną liczbę zapisuje etap VALIDATE (U-05). */
    public void estimateTokens(int estimate) {
        this.tokenCount = estimate;
        this.tokenCountExact = Boolean.FALSE;
    }

    /** Kto dodał próbkę; {@code null} — system (np. przed włączeniem Spring Security, M08). */
    public void createdBy(Long userId) {
        this.createdBy = userId;
    }

    /** {@code pending → validated}; inny stan to błąd programu, bo serwis sprawdza go pod blokadą wiersza. */
    public void approve(Long reviewer, Instant at) {
        requirePending();
        this.status = SampleStatus.VALIDATED;
        this.reviewedBy = reviewer;
        this.reviewedAt = at;
    }

    /** {@code pending → rejected} z powodem (CHECK {@code sample_rejected_has_reason}). */
    public void reject(RejectionReason reason, String comment, Long reviewer, Instant at) {
        requirePending();
        if (reason == null) {
            throw new IllegalArgumentException("odrzucenie wymaga powodu");
        }
        this.status = SampleStatus.REJECTED;
        this.rejectionReason = reason;
        this.rejectionComment = comment;
        this.reviewedBy = reviewer;
        this.reviewedAt = at;
    }

    private void requirePending() {
        if (status != SampleStatus.PENDING) {
            throw new IllegalStateException("próbka " + id + " nie jest pending, tylko " + status);
        }
    }

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostLoad
    @PostPersist
    void markPersisted() {
        newEntity = false;
    }
}
