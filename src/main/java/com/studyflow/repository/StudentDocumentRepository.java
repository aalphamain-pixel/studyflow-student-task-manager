package com.studyflow.repository;

import com.studyflow.model.StudentDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StudentDocumentRepository extends JpaRepository<StudentDocument, Long> {
    /** Metadata only — never loads the file bytes for the list view. */
    @Query("select d.id, d.name, d.contentType, d.sizeBytes, d.createdAt " +
           "from StudentDocument d where d.owner.id = :ownerId order by d.createdAt desc")
    List<Object[]> findMetaByOwnerId(@Param("ownerId") Long ownerId);

    Optional<StudentDocument> findByIdAndOwnerId(Long id, Long ownerId);
}
