package com.thali.pattern.state;

import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.Set;

/**
 * Design pattern: State. One class per order status; each class alone knows which actions are possible while an
 * order is in that status, where each action leads, and which roles may perform it. Adding or changing a rule
 * means touching one state class, and the services never contain "if status == ..." chains.
 */
public interface OrderState {

    /** The status this state represents. */
    OrderStatus status();

    /**
     * Tries to perform {@code action} as {@code actor} and returns the status the order moves to.
     *
     * @throws com.thali.exception.InvalidOrderTransitionException if this state does not allow the action at all (409)
     * @throws com.thali.exception.ActionNotPermittedException     if the action exists here but this role may not do it (403)
     */
    OrderStatus handle(OrderAction action, Role actor);

    /** Actions possible in this state, whoever performs them. Empty for finished orders. */
    Set<OrderAction> availableActions();
}
