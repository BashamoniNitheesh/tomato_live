package com.tomato.live.restaurant;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/restaurants")
@Tag(name = "Restaurants", description = "Restaurant directory and kitchen settings")
public class RestaurantController {

    private final RestaurantService restaurantService;

    public RestaurantController(RestaurantService restaurantService) {
        this.restaurantService = restaurantService;
    }

    @GetMapping
    @Operation(summary = "List restaurants with menus")
    public List<RestaurantService.RestaurantDto> list() {
        return restaurantService.listAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get restaurant details")
    public RestaurantService.RestaurantDto get(@PathVariable String id) {
        return restaurantService.getById(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RESTAURANT','ADMIN')")
    @Operation(summary = "Update restaurant profile or menu")
    public RestaurantService.RestaurantDto update(
            @PathVariable String id,
            @Valid @RequestBody RestaurantService.UpdateRestaurantRequest request,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return restaurantService.updateProfile(id, request, principal);
    }
}
