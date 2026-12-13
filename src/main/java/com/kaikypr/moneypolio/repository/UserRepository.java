package com.kaikypr.moneypolio.repository;

import com.kaikypr.moneypolio.entity.User;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface UserRepository extends Repository<User, Long> {

    Optional<User> findById(Long id);
}