package edu.ncu.systemdesign.rating;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ratings")
public class RatingController {
    private final RatingService ratings;
    private final CurrentUser currentUser;

    public RatingController(RatingService ratings, CurrentUser currentUser) {
        this.ratings = ratings;
        this.currentUser = currentUser;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RatingDtos.RatingView> submit(@RequestBody RatingDtos.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ratings.submit(currentUser.id(), request));
    }

    @GetMapping("/user/{userId}")
    RatingDtos.UserRatingView userRating(@PathVariable int userId) {
        return ratings.userRating(userId);
    }

    @GetMapping("/transaction/{transactionId}/status")
    RatingDtos.StatusView status(@PathVariable int transactionId) {
        return ratings.status(currentUser.id(), transactionId);
    }
}
