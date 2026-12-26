package com.tomato.live.evaluation;

import com.tomato.live.auth.Role;
import com.tomato.live.auth.User;
import com.tomato.live.auth.UserRepository;
import com.tomato.live.config.AppProperties;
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
import com.tomato.live.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class EvalActorsService {

    private final AppProperties properties;
    private final UserRepository userRepository;
    private final RiderRepository riderRepository;
    private final RestaurantRepository restaurantRepository;
    private final CustomerRepository customerRepository;
    private final RiderGeoStore riderGeoStore;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public EvalActorsService(
            AppProperties properties,
            UserRepository userRepository,
            RiderRepository riderRepository,
            RestaurantRepository restaurantRepository,
            CustomerRepository customerRepository,
            RiderGeoStore riderGeoStore,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.customerRepository = customerRepository;
        this.riderGeoStore = riderGeoStore;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public EvalDtos.CreateActorsResponse createActors(EvalDtos.CreateActorsRequest req) {
        if (!properties.getEval().isActorsEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Evaluation actor provisioning is disabled");
        }

        int capacity = req.riderCapacity() != null ? req.riderCapacity() : 2;
        double baseLat = req.near().lat();
        double baseLng = req.near().lng();
        String batchSuffix = UUID.randomUUID().toString().substring(0, 8);
        String sharedHash = passwordEncoder.encode("EvalActor-" + batchSuffix);
        Instant now = Instant.now();

        List<User> usersToSave = new ArrayList<>();
        List<Rider> ridersToSave = new ArrayList<>();
        List<Restaurant> restaurantsToSave = new ArrayList<>();
        List<Customer> customersToSave = new ArrayList<>();

        List<EvalDtos.EvalRiderActor> riderActors = new ArrayList<>();
        List<EvalDtos.EvalActor> restaurantActors = new ArrayList<>();
        List<EvalDtos.EvalActor> customerActors = new ArrayList<>();

        for (int i = 0; i < req.riders(); i++) {
            String email = "eval-rider-" + batchSuffix + "-" + i + "@tomato.live";
            User user = new User(email, sharedHash, Role.RIDER, "Eval Rider " + (i + 1));
            usersToSave.add(user);

            Rider rider = new Rider(
                    user.getId(),
                    user.getFullName(),
                    "+919000" + String.format("%06d", i),
                    capacity,
                    RiderStatus.ONLINE,
                    now
            );
            ridersToSave.add(rider);

            double latOffset = ((i % 11) - 5) * 0.0012;
            double lngOffset = (((i / 11) % 11) - 5) * 0.0012;
            double lat = clampLat(baseLat + latOffset);
            double lng = clampLng(baseLng + lngOffset);
            riderGeoStore.upsertLocation(rider.getId(), lat, lng, 90.0, 22.0, now);

            String token = jwtService.generateToken(user.getId(), user.getEmail(), Role.RIDER, rider.getId());
            riderActors.add(new EvalDtos.EvalRiderActor(rider.getId(), token, capacity));
        }

        for (int i = 0; i < req.restaurants(); i++) {
            String email = "eval-rest-" + batchSuffix + "-" + i + "@tomato.live";
            User user = new User(email, sharedHash, Role.RESTAURANT, "Tomato Partner Kitchen " + (i + 1));
            usersToSave.add(user);

            double latOffset = ((i % 5) - 2) * 0.0015;
            double lngOffset = (((i / 5) % 5) - 2) * 0.0015;
            Restaurant restaurant = new Restaurant(
                    user.getId(),
                    user.getFullName(),
                    "+918000" + String.format("%06d", i),
                    "Kitchen Hub " + (i + 1),
                    clampLat(baseLat + latOffset),
                    clampLng(baseLng + lngOffset),
                    "Multi-Cuisine",
                    RestaurantService.DEFAULT_MENU_JSON
            );
            restaurantsToSave.add(restaurant);

            String token = jwtService.generateToken(user.getId(), user.getEmail(), Role.RESTAURANT, restaurant.getId());
            restaurantActors.add(new EvalDtos.EvalActor(restaurant.getId(), token));
        }

        for (int i = 0; i < req.customers(); i++) {
            String email = "eval-cust-" + batchSuffix + "-" + i + "@tomato.live";
            User user = new User(email, sharedHash, Role.CUSTOMER, "Eval Customer " + (i + 1));
            usersToSave.add(user);

            double latOffset = ((i % 10) - 5) * 0.0015;
            double lngOffset = (((i / 10) % 10) - 5) * 0.0015;
            Customer customer = new Customer(
                    user.getId(),
                    user.getFullName(),
                    "+917000" + String.format("%06d", i),
                    "Customer Street " + (i + 1),
                    clampLat(baseLat + latOffset),
                    clampLng(baseLng + lngOffset)
            );
            customersToSave.add(customer);

            String token = jwtService.generateToken(user.getId(), user.getEmail(), Role.CUSTOMER, customer.getId());
            customerActors.add(new EvalDtos.EvalActor(customer.getId(), token));
        }

        if (!usersToSave.isEmpty()) userRepository.saveAll(usersToSave);
        if (!ridersToSave.isEmpty()) riderRepository.saveAll(ridersToSave);
        if (!restaurantsToSave.isEmpty()) restaurantRepository.saveAll(restaurantsToSave);
        if (!customersToSave.isEmpty()) customerRepository.saveAll(customersToSave);

        return new EvalDtos.CreateActorsResponse(riderActors, restaurantActors, customerActors);
    }

    private double clampLat(double lat) {
        return Math.max(-89.9, Math.min(89.9, lat));
    }

    private double clampLng(double lng) {
        return Math.max(-179.9, Math.min(179.9, lng));
    }
}
