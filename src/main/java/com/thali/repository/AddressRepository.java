package com.thali.repository;

import com.thali.model.Address;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AddressRepository extends JpaRepository<Address, Long> {

    List<Address> findByUserId(Long userId);

    /** Default address first, then newest. */
    List<Address> findByUserIdOrderByDefaultAddressDescCreatedAtDesc(Long userId);

    /** Ownership built into the query: someone else's address is simply not found. */
    Optional<Address> findByIdAndUserId(Long id, Long userId);
}
