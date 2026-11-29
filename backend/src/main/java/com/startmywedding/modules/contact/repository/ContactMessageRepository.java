package com.startmywedding.modules.contact.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.startmywedding.modules.contact.entity.ContactMessage;

public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
}
