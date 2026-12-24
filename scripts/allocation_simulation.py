import random
from statistics import mean

TOTAL_SPACES = 45
TRIALS = 10_000
SEED = 42

OCCUPANCY_LEVELS = (0, 15, 30, 36, 40, 44)


def simulate():
    rng = random.Random(SEED)

    print(
        "Occupancy | Free-choice | ParkFlow | "
        "Theoretical"
    )

    for occupied_count in OCCUPANCY_LEVELS:
        unsuccessful_inspections = []

        for _ in range(TRIALS):
            occupied = set(
                rng.sample(
                    range(TOTAL_SPACES),
                    occupied_count
                )
            )

            first_available = next(
                space
                for space in range(TOTAL_SPACES)
                if space not in occupied
            )

            unsuccessful_inspections.append(
                first_available
            )

        free_choice = mean(
            unsuccessful_inspections
        )

        # Assigned-space compliance assumption.
        parkflow = 0.0

        free_spaces = TOTAL_SPACES - occupied_count

        theoretical = (
            occupied_count / (free_spaces + 1)
        )

        occupancy = occupied_count / TOTAL_SPACES

        print(
            f"{occupancy:9.1%} | "
            f"{free_choice:11.2f} | "
            f"{parkflow:8.2f} | "
            f"{theoretical:11.2f}"
        )


if __name__ == "__main__":
    simulate()