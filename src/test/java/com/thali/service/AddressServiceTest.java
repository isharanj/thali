package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.thali.dto.AddressRequest;
import com.thali.dto.AddressResponse;
import com.thali.model.Address;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock AddressRepository addressRepository;
    @Mock UserService userService;
    @InjectMocks AddressService addressService;

    private final User customer = withId(new User(EMAIL, "h", "Asha", Role.CUSTOMER), 5L);

    private static AddressRequest request(boolean makeDefault) {
        return new AddressRequest(" Home ", " 4 FC Road ", "  ", " Pune ", " 411004 ", null, null, makeDefault);
    }

    private void stubSave() {
        when(addressRepository.save(any(Address.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void firstAddressBecomesTheDefaultAndInputIsTrimmed() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(addressRepository.findByUserId(5L)).thenReturn(List.of());
        stubSave();

        AddressResponse response = addressService.create(EMAIL, request(false));

        assertThat(response.defaultAddress()).isTrue();
        assertThat(response.label()).isEqualTo("Home");
        assertThat(response.line1()).isEqualTo("4 FC Road");
        assertThat(response.line2()).isNull();      // blank becomes null
        assertThat(response.city()).isEqualTo("Pune");
        assertThat(response.postalCode()).isEqualTo("411004");
    }

    @Test
    void laterAddressesAreNotDefaultUnlessAskedAndOldDefaultIsKept() {
        Address existing = new Address(customer, "Office", "1 Work St", "Pune", "411001");
        existing.setDefaultAddress(true);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(addressRepository.findByUserId(5L)).thenReturn(List.of(existing));
        stubSave();

        AddressResponse response = addressService.create(EMAIL, request(false));

        assertThat(response.defaultAddress()).isFalse();
        assertThat(existing.isDefaultAddress()).isTrue();
    }

    @Test
    void makeDefaultMovesTheDefaultFlag() {
        Address existing = new Address(customer, "Office", "1 Work St", "Pune", "411001");
        existing.setDefaultAddress(true);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(addressRepository.findByUserId(5L)).thenReturn(List.of(existing));
        stubSave();

        AddressResponse response = addressService.create(EMAIL, request(true));

        assertThat(response.defaultAddress()).isTrue();
        assertThat(existing.isDefaultAddress()).isFalse(); // only one default at a time
    }

    @Test
    void listOwnReturnsTheCallersAddresses() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(addressRepository.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(5L))
            .thenReturn(List.of(new Address(customer, "Home", "4 FC Road", "Pune", "411004")));

        assertThat(addressService.listOwn(EMAIL)).extracting(AddressResponse::label).containsExactly("Home");
    }
}
