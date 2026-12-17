package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DatasetSnapshotMemberRepository extends JpaRepository<DatasetSnapshotMember, DatasetSnapshotMemberId> {
}
