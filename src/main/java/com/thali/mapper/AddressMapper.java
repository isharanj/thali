package com.thali.mapper;

import com.thali.dto.AddressResponse;
import com.thali.model.Address;

public final class AddressMapper {

    private AddressMapper() {
    }

    public static AddressResponse toResponse(Address address) {
        return new AddressResponse(address.getId(), address.getLabel(), address.getLine1(), address.getLine2(),
            address.getCity(), address.getPostalCode(), address.getLatitude(), address.getLongitude(), address.isDefaultAddress());
    }
}
