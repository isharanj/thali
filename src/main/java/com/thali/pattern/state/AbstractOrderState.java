package com.thali.pattern.state;

import com.thali.exception.ActionNotPermittedException;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shared mechanics of every state: look the action up in the state's own transition table, then check the role.
 * Concrete states only declare their table.
 *
 * The order of checks matters: an action this state does not offer is a 409 for everyone (the order is simply in
 * the wrong state), while an action that exists but is reserved for another role is a 403.
 */
public abstract class AbstractOrderState implements OrderState {

    private final Map<OrderAction, Transition> transitions;

    protected AbstractOrderState(Map<OrderAction, Transition> transitions) {
        EnumMap<OrderAction, Transition> copy = new EnumMap<>(OrderAction.class);
        copy.putAll(transitions);
        this.transitions = Collections.unmodifiableMap(copy);
    }

    @Override
    public OrderStatus handle(OrderAction action, Role actor) {
        Transition transition = transitions.get(action);
        if (transition == null) {
            throw new InvalidOrderTransitionException(invalidMessage(action));
        }
        if (!transition.allowedRoles().contains(actor)) {
            throw new ActionNotPermittedException(permissionMessage(action, transition));
        }
        return transition.next();
    }

    @Override
    public Set<OrderAction> availableActions() {
        return transitions.keySet();
    }

    private String invalidMessage(OrderAction action) {
        String next = transitions.isEmpty()
            ? "This order is finished and can no longer be changed."
            : "What can be done now: " + transitions.keySet().stream().map(OrderAction::label).collect(Collectors.joining(", ")) + ".";
        return "Cannot " + action.label() + " an order that is " + status() + ". " + next;
    }

    private String permissionMessage(OrderAction action, Transition transition) {
        String roles = transition.allowedRoles().stream().map(Role::name).sorted().collect(Collectors.joining(" or "));
        return "Only " + roles + " can " + action.label() + " an order.";
    }
}
