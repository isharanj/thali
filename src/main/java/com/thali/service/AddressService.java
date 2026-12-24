package com.thali.service;

import com.thali.dto.AddressRequest;
import com.thali.dto.AddressResponse;
import com.thali.mapper.AddressMapper;
import com.thali.model.Address;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AddressService {

    private final AddressRepository addressRepository;
    private final UserService userService;

    public AddressService(AddressRepository addressRepository, UserService userService) {
        this.addressRepository = addressRepository;
        this.userService = userService;
    }

    @Transactional
    public AddressResponse create(String customerEmail, AddressRequest request) {
        User customer = userService.requireUser(customerEmail);
        List<Address> existing = addressRepository.findByUserId(customer.getId());

        boolean makeDefault = request.makeDefault() || existing.isEmpty(); // the first address is the default
        if (makeDefault) {
            existing.forEach(address -> address.setDefaultAddress(false)); // only one default at a time
        }

        Address address = new Address(customer, request.label().trim(), request.line1().trim(), request.city().trim(), request.postalCode().trim());
        address.setLine2(request.line2() == null || request.line2().isBlank() ? null : request.line2().trim());
        address.setLatitude(request.latitude());
        address.setLongitude(request.longitude());
        address.setDefaultAddress(makeDefault);
        return AddressMapper.toResponse(addressRepository.save(address));
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> listOwn(String customerEmail) {
        User customer = userService.requireUser(customerEmail);
        return addressRepository.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(customer.getId()).stream()
            .map(AddressMapper::toResponse)
            .toList();
    }
}
