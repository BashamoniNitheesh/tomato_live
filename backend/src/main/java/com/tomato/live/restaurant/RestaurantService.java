package com.tomato.live.restaurant;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.GeoUtils;
import com.tomato.live.common.IdValidator;
import com.tomato.live.exception.ApiException;
import com.tomato.live.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@Service
public class RestaurantService {

    public static final String DEFAULT_MENU_JSON = """
            [
              {"name":"Tomato Signature Pizza","category":"Pizza","price":299,"description":"Wood-fired crust with San Marzano tomatoes and fresh mozzarella"},
              {"name":"Hyderabadi Dum Biryani","category":"Biryani","price":320,"description":"Aromatic basmati rice slow cooked with saffron and spices"},
              {"name":"Charcoal Paneer Tikka","category":"North Indian","price":250,"description":"Smoky marinated cottage cheese served with mint chutney"},
              {"name":"Crispy Smash Burger","category":"Burgers","price":220,"description":"Double seared patty with cheddar and house tomato relish"}
            ]
            """;

    private final RestaurantRepository restaurantRepository;
    private final ObjectMapper objectMapper;

    public RestaurantService(RestaurantRepository restaurantRepository, ObjectMapper objectMapper) {
        this.restaurantRepository = restaurantRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<RestaurantDto> listAll() {
        return restaurantRepository.findAll().stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public RestaurantDto getById(String id) {
        IdValidator.requireValidId(id, "restaurant id");
        Restaurant restaurant = restaurantRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        return toDto(restaurant);
    }

    @Transactional
    public RestaurantDto updateProfile(String id, UpdateRestaurantRequest req, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(id, "restaurant id");
        if (!principal.isAdmin() && !id.equals(principal.actorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cannot modify another restaurant");
        }
        Restaurant r = restaurantRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        if (req.name() != null && !req.name().isBlank()) r.setName(req.name().trim());
        if (req.address() != null && !req.address().isBlank()) r.setAddress(req.address().trim());
        if (req.cuisine() != null) r.setCuisine(req.cuisine().trim());
        if (req.open() != null) r.setOpen(req.open());
        if (req.lat() != null || req.lng() != null) {
            if (req.lat() == null || req.lng() == null || !GeoUtils.isValidCoordinates(req.lat(), req.lng())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid restaurant coordinates");
            }
            r.setLat(req.lat());
            r.setLng(req.lng());
        }
        if (req.menu() != null) {
            try {
                r.setMenuJson(objectMapper.writeValueAsString(req.menu()));
            } catch (Exception e) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid menu format");
            }
        }
        return toDto(restaurantRepository.save(r));
    }

    public RestaurantDto toDto(Restaurant r) {
        List<MenuItemDto> menu = List.of();
        if (r.getMenuJson() != null && !r.getMenuJson().isBlank()) {
            try {
                menu = objectMapper.readValue(r.getMenuJson(), new TypeReference<>() {});
            } catch (Exception ignored) {
                menu = List.of();
            }
        }
        return new RestaurantDto(
                r.getId(),
                r.getName(),
                r.getPhone(),
                r.getAddress(),
                r.getLat(),
                r.getLng(),
                r.getCuisine(),
                r.isOpen(),
                menu
        );
    }

    public record MenuItemDto(
            @NotBlank String name,
            String category,
            @NotNull @DecimalMin("1") BigDecimal price,
            String description
    ) {}

    public record RestaurantDto(
            String id,
            String name,
            String phone,
            String address,
            double lat,
            double lng,
            String cuisine,
            boolean open,
            List<MenuItemDto> menu
    ) {}

    public record UpdateRestaurantRequest(
            @Size(max = 150) String name,
            @Size(max = 500) String address,
            @Size(max = 100) String cuisine,
            Double lat,
            Double lng,
            Boolean open,
            List<@Valid MenuItemDto> menu
    ) {}
}
