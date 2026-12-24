package com.thali.dto;

import com.thali.model.Role;

/** A public throwaway login for the demo. The password is included on purpose: it is printed in the README as well. */
public record DemoAccountResponse(Role role, String email, String password) {
}
