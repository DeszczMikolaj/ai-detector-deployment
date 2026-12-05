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
