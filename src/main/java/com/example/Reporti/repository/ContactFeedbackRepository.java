package com.example.Reporti.repository;

import com.example.Reporti.model.ContactFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContactFeedbackRepository extends JpaRepository<ContactFeedback, Long> {

    List<ContactFeedback> findAllByOrderByCreatedAtDesc();
}
