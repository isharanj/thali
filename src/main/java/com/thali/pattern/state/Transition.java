package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Set;

/** One allowed move out of a state: where the order goes, and which roles may trigger it. */
public record Transition(OrderStatus next, Set<Role> allowedRoles) {

    public static Transition to(OrderStatus next, Role... roles) {
        return new Transition(next, Set.of(roles));
    }
}
