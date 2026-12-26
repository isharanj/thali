package com.thali.config;

import com.thali.model.Address;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import com.thali.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gives the demo customer a saved address with a map position, so the live map has a house to ride to and checkout needs no typing.
 * Separate from {@link DemoDataSeeder}, so demo databases made before the map existed get it as well. Added only once.
 */
@Component
@Profile("demo")
@Order(4)
public class DemoAddressSeeder implements ApplicationRunner {

    static final String LABEL = "Demo home";

    private final UserRepository userRepository;
    private final AddressRepository addressRepository;

    public DemoAddressSeeder(UserRepository userRepository, AddressRepository addressRepository) {
        this.userRepository = userRepository;
        this.addressRepository = addressRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        User customer = userRepository.findByEmail(DemoDataSeeder.CUSTOMER_EMAIL).orElse(null);
        if (customer == null) {
            return;
        }
        List<Address> existing = addressRepository.findByUserId(customer.getId());
        if (existing.stream().anyMatch(address -> address.getLabel().equals(LABEL))) {
            return;
        }
        existing.forEach(address -> address.setDefaultAddress(false)); // only one default at a time
        Address home = new Address(customer, LABEL, "Flat 4, Rose Apartments", "Pune", "411001");
        home.setLatitude(new BigDecimal("18.5286"));
        home.setLongitude(new BigDecimal("73.8748"));
        home.setDefaultAddress(true);
        addressRepository.save(home);
    }
}
