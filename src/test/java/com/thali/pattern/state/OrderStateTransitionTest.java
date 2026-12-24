package com.thali.pattern.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.exception.ActionNotPermittedException;
import com.thali.exception.InvalidOrderTransitionException;
import com.thali.model.OrderStatus;
import com.thali.model.Role;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests the whole rulebook: EVERY order status x EVERY action x EVERY role (6 x 6 x 4 = 144 combinations).
 * The expected results come from the table below, written out by hand and independent of the state classes,
 * so a wrong rule in a state class makes a test fail.
 */
class OrderStateTransitionTest {

    private record Move(OrderStatus from, OrderAction action, Role role) {
    }

    /** The only moves that are allowed, and where they lead. */
    private static final Map<Move, OrderStatus> ALLOWED = Map.of(
        new Move(OrderStatus.PLACED, OrderAction.ACCEPT, Role.RESTAURANT_OWNER), OrderStatus.ACCEPTED,
        new Move(OrderStatus.PLACED, OrderAction.REJECT, Role.RESTAURANT_OWNER), OrderStatus.CANCELLED,
        new Move(OrderStatus.PLACED, OrderAction.CANCEL, Role.CUSTOMER), OrderStatus.CANCELLED,
        new Move(OrderStatus.ACCEPTED, OrderAction.START_PREPARING, Role.RESTAURANT_OWNER), OrderStatus.PREPARING,
        new Move(OrderStatus.ACCEPTED, OrderAction.CANCEL, Role.CUSTOMER), OrderStatus.CANCELLED,
        new Move(OrderStatus.PREPARING, OrderAction.PICK_UP, Role.DELIVERY_PARTNER), OrderStatus.OUT_FOR_DELIVERY,
        new Move(OrderStatus.OUT_FOR_DELIVERY, OrderAction.DELIVER, Role.DELIVERY_PARTNER), OrderStatus.DELIVERED);

    private final OrderStateFactory factory = new OrderStateFactory(List.of(
        new PlacedState(), new AcceptedState(), new PreparingState(),
        new OutForDeliveryState(), new DeliveredState(), new CancelledState()));

    static Stream<Arguments> everyCombination() {
        return Stream.of(OrderStatus.values()).flatMap(status ->
            Stream.of(OrderAction.values()).flatMap(action ->
                Stream.of(Role.values()).map(role -> Arguments.of(status, action, role))));
    }

    @ParameterizedTest(name = "{0} + {1} by {2}")
    @MethodSource("everyCombination")
    void everyCombinationBehavesAccordingToTheRulebook(OrderStatus status, OrderAction action, Role role) {
        OrderState state = factory.stateFor(status);
        OrderStatus expectedNext = ALLOWED.get(new Move(status, action, role));
        boolean stateOffersTheAction = ALLOWED.keySet().stream().anyMatch(move -> move.from() == status && move.action() == action);

        if (expectedNext != null) {
            assertThat(state.handle(action, role)).isEqualTo(expectedNext);
        } else if (stateOffersTheAction) {
            assertThatThrownBy(() -> state.handle(action, role)).isInstanceOf(ActionNotPermittedException.class); // right moment, wrong person: 403
        } else {
            assertThatThrownBy(() -> state.handle(action, role)).isInstanceOf(InvalidOrderTransitionException.class); // wrong moment: 409
        }
    }

    @Test
    void exactlySevenMovesAreAllowedInTotal() {
        long allowed = everyCombination().filter(args -> {
            Object[] values = args.get();
            try {
                factory.stateFor((OrderStatus) values[0]).handle((OrderAction) values[1], (Role) values[2]);
                return true;
            } catch (RuntimeException ex) {
                return false;
            }
        }).count();

        assertThat(allowed).isEqualTo(ALLOWED.size()).isEqualTo(7);
    }

    // ---- the business rules, in plain words ----

    @Test
    void happyPathWalksThroughEveryStatusInOrder() {
        OrderStatus status = OrderStatus.PLACED;
        status = factory.stateFor(status).handle(OrderAction.ACCEPT, Role.RESTAURANT_OWNER);
        assertThat(status).isEqualTo(OrderStatus.ACCEPTED);
        status = factory.stateFor(status).handle(OrderAction.START_PREPARING, Role.RESTAURANT_OWNER);
        assertThat(status).isEqualTo(OrderStatus.PREPARING);
        status = factory.stateFor(status).handle(OrderAction.PICK_UP, Role.DELIVERY_PARTNER);
        assertThat(status).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
        status = factory.stateFor(status).handle(OrderAction.DELIVER, Role.DELIVERY_PARTNER);
        assertThat(status).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    void customerCanCancelOnlyBeforePreparing() {
        assertThat(factory.stateFor(OrderStatus.PLACED).handle(OrderAction.CANCEL, Role.CUSTOMER)).isEqualTo(OrderStatus.CANCELLED);
        assertThat(factory.stateFor(OrderStatus.ACCEPTED).handle(OrderAction.CANCEL, Role.CUSTOMER)).isEqualTo(OrderStatus.CANCELLED);
        for (OrderStatus tooLate : List.of(OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED)) {
            assertThatThrownBy(() -> factory.stateFor(tooLate).handle(OrderAction.CANCEL, Role.CUSTOMER))
                .as("customer cancel while %s", tooLate)
                .isInstanceOf(InvalidOrderTransitionException.class);
        }
    }

    @Test
    void restaurantCanRejectOnlyWhilePlaced() {
        assertThat(factory.stateFor(OrderStatus.PLACED).handle(OrderAction.REJECT, Role.RESTAURANT_OWNER)).isEqualTo(OrderStatus.CANCELLED);
        for (OrderStatus later : List.of(OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED)) {
            assertThatThrownBy(() -> factory.stateFor(later).handle(OrderAction.REJECT, Role.RESTAURANT_OWNER))
                .as("reject while %s", later)
                .isInstanceOf(InvalidOrderTransitionException.class);
        }
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"DELIVERED", "CANCELLED"})
    void finishedOrdersAcceptNothingFromAnyone(OrderStatus finished) {
        OrderState state = factory.stateFor(finished);

        assertThat(state.availableActions()).isEmpty();
        for (OrderAction action : OrderAction.values()) {
            for (Role role : Role.values()) {
                assertThatThrownBy(() -> state.handle(action, role)).isInstanceOf(InvalidOrderTransitionException.class);
            }
        }
    }

    @Test
    void onlyTheDeliveryPartnerCanPickUpAndOnlyOnceTheFoodIsBeingPrepared() {
        OrderState preparing = factory.stateFor(OrderStatus.PREPARING);

        assertThat(preparing.handle(OrderAction.PICK_UP, Role.DELIVERY_PARTNER)).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
        assertThatThrownBy(() -> preparing.handle(OrderAction.PICK_UP, Role.RESTAURANT_OWNER)).isInstanceOf(ActionNotPermittedException.class);
        for (OrderStatus other : List.of(OrderStatus.PLACED, OrderStatus.ACCEPTED, OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED, OrderStatus.CANCELLED)) {
            assertThatThrownBy(() -> factory.stateFor(other).handle(OrderAction.PICK_UP, Role.DELIVERY_PARTNER))
                .as("pick up while %s", other)
                .isInstanceOf(InvalidOrderTransitionException.class);
        }
    }

    @Test
    void adminHasNoOrderActions() {
        for (OrderStatus status : OrderStatus.values()) {
            for (OrderAction action : OrderAction.values()) {
                assertThatThrownBy(() -> factory.stateFor(status).handle(action, Role.ADMIN)).isInstanceOf(RuntimeException.class);
            }
        }
    }

    // ---- each state reports its own options ----

    @Test
    void eachStateListsItsOwnActions() {
        assertThat(factory.stateFor(OrderStatus.PLACED).availableActions())
            .containsExactlyInAnyOrder(OrderAction.ACCEPT, OrderAction.REJECT, OrderAction.CANCEL);
        assertThat(factory.stateFor(OrderStatus.ACCEPTED).availableActions())
            .containsExactlyInAnyOrder(OrderAction.START_PREPARING, OrderAction.CANCEL);
        assertThat(factory.stateFor(OrderStatus.PREPARING).availableActions()).containsExactly(OrderAction.PICK_UP);
        assertThat(factory.stateFor(OrderStatus.OUT_FOR_DELIVERY).availableActions()).containsExactly(OrderAction.DELIVER);
        assertThat(factory.stateFor(OrderStatus.DELIVERED).availableActions()).isEmpty();
        assertThat(factory.stateFor(OrderStatus.CANCELLED).availableActions()).isEmpty();
    }

    @Test
    void eachStateReportsItsOwnStatus() {
        for (OrderStatus status : OrderStatus.values()) {
            assertThat(factory.stateFor(status).status()).isEqualTo(status);
        }
    }

    // ---- clear errors ----

    @Test
    void invalidTransitionMessageSaysWhatWentWrongAndWhatIsPossible() {
        assertThatThrownBy(() -> factory.stateFor(OrderStatus.PREPARING).handle(OrderAction.CANCEL, Role.CUSTOMER))
            .isInstanceOf(InvalidOrderTransitionException.class)
            .hasMessage("Cannot cancel an order that is PREPARING. What can be done now: pick up.");
    }

    @Test
    void invalidTransitionOnAFinishedOrderSaysItIsFinished() {
        assertThatThrownBy(() -> factory.stateFor(OrderStatus.DELIVERED).handle(OrderAction.CANCEL, Role.CUSTOMER))
            .isInstanceOf(InvalidOrderTransitionException.class)
            .hasMessage("Cannot cancel an order that is DELIVERED. This order is finished and can no longer be changed.");
    }

    @Test
    void wrongRoleMessageNamesTheRoleThatMay() {
        assertThatThrownBy(() -> factory.stateFor(OrderStatus.PLACED).handle(OrderAction.ACCEPT, Role.CUSTOMER))
            .isInstanceOf(ActionNotPermittedException.class)
            .hasMessage("Only RESTAURANT_OWNER can accept an order.");
    }

    @Test
    void invalidTransitionExposesAMachineReadableCode() {
        InvalidOrderTransitionException exception = new InvalidOrderTransitionException("x");

        assertThat(exception.getCode()).isEqualTo("INVALID_ORDER_TRANSITION");
    }
}
