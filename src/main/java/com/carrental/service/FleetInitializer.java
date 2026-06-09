package com.carrental.service;

import com.carrental.enums.CarType;
import com.carrental.model.Car;
import com.carrental.repository.CarRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Seeds the fleet on startup.
 * Not active in the "test" profile — tests manage their own data.
 *
 * Fleet configuration:
 *   - 3 Sedans (budget-friendly)
 *   - 2 SUVs  (family/adventure)
 *   - 1 Van   (group travel — intentionally limited to make "no availability" easy to test)
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class FleetInitializer implements CommandLineRunner {

    private final CarRepository carRepository;

    @Override
    public void run(String... args) {
        if (carRepository.count() > 0) {
            log.info("Fleet already seeded, skipping.");
            return;
        }

        List<Car> fleet = Arrays.asList(
                // Sedans
                Car.builder().licensePlate("SED-001").type(CarType.SEDAN).model("Toyota Camry").build(),
                Car.builder().licensePlate("SED-002").type(CarType.SEDAN).model("Honda Accord").build(),
                Car.builder().licensePlate("SED-003").type(CarType.SEDAN).model("Volkswagen Passat").build(),
                // SUVs
                Car.builder().licensePlate("SUV-001").type(CarType.SUV).model("Ford Explorer").build(),
                Car.builder().licensePlate("SUV-002").type(CarType.SUV).model("Toyota RAV4").build(),
                // Vans
                Car.builder().licensePlate("VAN-001").type(CarType.VAN).model("Mercedes Vito").build()
        );

        carRepository.saveAll(fleet);
        log.info("Fleet seeded: {} cars ({} SEDANs, {} SUVs, {} VANs)",
                fleet.size(),
                fleet.stream().filter(c -> c.getType() == CarType.SEDAN).count(),
                fleet.stream().filter(c -> c.getType() == CarType.SUV).count(),
                fleet.stream().filter(c -> c.getType() == CarType.VAN).count());
    }
}
