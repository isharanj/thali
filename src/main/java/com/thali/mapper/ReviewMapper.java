package com.thali.mapper;

import com.thali.dto.ReviewResponse;
import com.thali.model.Review;

public final class ReviewMapper {

    private ReviewMapper() {
    }

    public static ReviewResponse toResponse(Review review) {
        return new ReviewResponse(review.getId(), review.getRating(), review.getComment(),
            publicName(review.getCustomer().getFullName()), review.getCreatedAt());
    }

    /** "Asha Rao Kulkarni" becomes "Asha K.": anyone can read reviews, so the full name stays private. */
    static String publicName(String fullName) {
        String[] parts = fullName.trim().split("\\s+");
        return parts.length == 1 ? parts[0] : parts[0] + " " + Character.toString(parts[parts.length - 1].codePointAt(0)) + ".";
    }
}
