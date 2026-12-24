
# Parking Space Search Effort — Model-based Analysis

## Objective

Evaluate how advance parking-space assignment can eliminate
unsuccessful availability inspections under a simplified
parking-search model.

This analysis is not a real-world congestion benchmark.

## Methodology

- Parking capacity: 45 spaces across three floors.
- Occupied spaces are sampled uniformly without replacement.
- Six occupancy levels are evaluated.
- 10,000 independent trials per occupancy level.
- Random seed: 42.
- Both strategies use the same parking-state assumptions.

### Baseline: Free-choice parking

The driver inspects parking spaces sequentially until an
available space is found.

### Priority-based allocation

The server identifies the first available space in priority
order before the driver enters the parking area.

The driver is assumed to trust and follow the assignment.

### Metric

An unsuccessful inspection occurs when a driver checks
an occupied space before finding an available space.

The assigned-space model assumes zero unsuccessful
inspections by construction.

## Results

| Occupancy | Free-choice | Assigned-space model |
| ---: | ---: | ---: |
| 0.0% | 0.00 | 0.00 |
| 33.3% | 0.49 | 0.00 |
| 66.7% | 1.88 | 0.00 |
| 80.0% | 3.59 | 0.00 |
| 88.9% | 6.82 | 0.00 |
| 97.8% | 22.00 | 0.00 |

Values represent mean unsuccessful inspections per arrival.

## Reproduction

From the repository root:

```bash
python3 scripts/allocation_simulation.py
```

Only the Python standard library is required.

## Interpretation

Under the specified assumptions, sequential parking search
requires more unsuccessful inspections as occupancy increases.

Advance assignment removes the driver's need to inspect
alternative spaces for availability.

This illustrates the motivation behind ParkFlow's allocation
approach. It does not independently validate the server's
implementation or establish real-world traffic improvements.

## Limitations

- Physical occupancy and logical assignments may differ.
- Perfect assignment information and driver compliance
  are assumed.
- Occupied spaces are uniformly distributed, which may
  differ from priority-based allocation in actual operation.
- Vehicle arrivals, departures and traffic interactions
  are not simulated.
- Driving distance, search time, queue length and congestion
  are not measured.
- Server-side query cost and allocation latency are excluded.
- Fully occupied lots are excluded because successful
  parking is impossible under either strategy.

The results are model-based illustrations, not measured
real-world performance improvements.
