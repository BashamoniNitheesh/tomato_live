package com.tomato.live.auth;

import com.tomato.live.common.GeoUtils;
import com.tomato.live.customer.Customer;
import com.tomato.live.customer.CustomerRepository;
import com.tomato.live.exception.ApiException;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.restaurant.Restaurant;
import com.tomato.live.restaurant.RestaurantRepository;
import com.tomato.live.restaurant.RestaurantService;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import com.tomato.live.security.AuthenticatedPrincipal;
import com.tomato.live.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuthService {

    private static final double DEFAULT_LAT = 17.3850;
    private static final double DEFAULT_LNG = 78.4867;

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderGeoStore riderGeoStore;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            CustomerRepository customerRepository,
            RestaurantRepository restaurantRepository,
            RiderRepository riderRepository,
            RiderGeoStore riderGeoStore,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.riderGeoStore = riderGeoStore;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }

        Role role = req.role() != null ? req.role() : Role.CUSTOMER;
        String displayName = (req.name() != null && !req.name().isBlank())
                ? req.name().trim()
                : normalizedEmail.substring(0, normalizedEmail.indexOf('@'));

        if (req.lat() != null || req.lng() != null) {
            if (req.lat() == null || req.lng() == null || !GeoUtils.isValidCoordinates(req.lat(), req.lng())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid latitude or longitude");
            }
        }

        User user = userRepository.save(new User(
                normalizedEmail,
                passwordEncoder.encode(req.password()),
                role,
                displayName
        ));

        String actorId = switch (role) {
            case CUSTOMER -> {
                Customer customer = customerRepository.save(new Customer(
                        user.getId(),
                        displayName,
                        req.phone(),
                        req.address() != null ? req.address() : "Hyderabad Central",
                        req.lat() != null ? req.lat() : DEFAULT_LAT,
                        req.lng() != null ? req.lng() : DEFAULT_LNG
                ));
                yield customer.getId();
            }
            case RESTAURANT -> {
                Restaurant restaurant = restaurantRepository.save(new Restaurant(
                        user.getId(),
                        displayName,
                        req.phone(),
                        req.address() != null ? req.address() : "Tomato Kitchen Hub",
                        req.lat() != null ? req.lat() : DEFAULT_LAT,
                        req.lng() != null ? req.lng() : DEFAULT_LNG,
                        req.cuisine() != null ? req.cuisine() : "Multi-Cuisine",
                        RestaurantService.DEFAULT_MENU_JSON
                ));
                yield restaurant.getId();
            }
            case RIDER -> {
                int cap = req.capacity() != null ? req.capacity() : 2;
                boolean hasCoords = req.lat() != null && req.lng() != null;
                Instant now = hasCoords ? Instant.now() : null;
                Rider rider = riderRepository.save(new Rider(
                        user.getId(),
                        displayName,
                        req.phone(),
                        cap,
                        hasCoords ? RiderStatus.ONLINE : RiderStatus.OFFLINE,
                        now
                ));
                if (hasCoords) {
                    riderGeoStore.upsertLocation(rider.getId(), req.lat(), req.lng(), null, null, now);
                }
                yield rider.getId();
            }
            case ADMIN -> user.getId();
        };

        String token = jwtService.generateToken(user.getId(), user.getEmail(), role, actorId);
        return new AuthDtos.AuthResponse(token, "Bearer", user.getId(), user.getEmail(), role, actorId, user.getFullName());
    }

    @Transactional(readOnly = true)
    public AuthDtos.AuthResponse login(AuthDtos.LoginRequest req) {
        User user = userRepository.findByEmailIgnoreCase(req.email().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        String actorId = resolveActorId(user);
        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole(), actorId);
        return new AuthDtos.AuthResponse(token, "Bearer", user.getId(), user.getEmail(), user.getRole(), actorId, user.getFullName());
    }

    @Transactional(readOnly = true)
    public AuthDtos.AuthResponse me(AuthenticatedPrincipal principal) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
        return new AuthDtos.AuthResponse(null, "Bearer", user.getId(), user.getEmail(), user.getRole(), principal.actorId(), user.getFullName());
    }

    private String resolveActorId(User user) {
        return switch (user.getRole()) {
            case CUSTOMER -> customerRepository.findByUserId(user.getId()).map(Customer::getId).orElse(user.getId());
            case RESTAURANT -> restaurantRepository.findByUserId(user.getId()).map(Restaurant::getId).orElse(user.getId());
            case RIDER -> riderRepository.findByUserId(user.getId()).map(Rider::getId).orElse(user.getId());
            case ADMIN -> user.getId();
        };
    }
}
