package com.thali.pattern.strategy.assistant;

import com.thali.dto.CartOfferResponse;
import com.thali.service.OfferService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

// Design pattern: Strategy - one interchangeable lookup of the assistant: the current offers.
@Component
public class ListOffersTool implements AssistantTool {

    private final OfferService offerService;

    public ListOffersTool(OfferService offerService) {
        this.offerService = offerService;
    }

    @Override
    public String name() {
        return "list_offers";
    }

    @Override
    public String description() {
        return "Lists the coupons customers can use now. If the customer's cart has dishes in it, each coupon also says how many rupees "
            + "it saves on that cart or why it cannot be used yet, biggest saving first.";
    }

    @Override
    public Object run(String customerEmail, ToolArguments arguments) {
        List<CartOfferResponse> forCart = offerService.listForCart(customerEmail);
        return forCart.isEmpty() // an empty cart, or no offers at all
            ? Map.of("checkedAgainstCart", false, "offers", offerService.listCurrent())
            : Map.of("checkedAgainstCart", true, "offers", forCart);
    }
}
