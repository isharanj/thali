package com.thali.pattern.state;

/** Things someone can try to do to an order. Whether it works depends on the order's current state and the person's role. */
public enum OrderAction {
    ACCEPT("accept"),
    REJECT("reject"),
    START_PREPARING("start preparing"),
    PICK_UP("pick up"),
    DELIVER("deliver"),
    CANCEL("cancel");

    private final String label;

    OrderAction(String label) {
        this.label = label;
    }

    /** Lower-case wording for error messages, e.g. "Cannot cancel an order that is PREPARING". */
    public String label() {
        return label;
    }
}
