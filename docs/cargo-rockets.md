# Cargo rockets (needs Ad Astra)

- **Cargo Rocket**: no seat, 54 slots of cargo, 16 000 mB fuel (config `cargoRocket.fuelCapacity`), counts as tier 2 (`cargoRocket.tier`). Stand it on an Ad Astra launch pad.
- **Fuel Loader**: fills the fuel tank of any vehicle in its working area (port of the Ad Astra: Giselle Addon loader, MIT).
- **Cargo Loader**: put it against the launch pad. Items in its 27 slots (hand, hopper, pipe) go into the rocket, fuel in its tank goes into the rocket tank. The first time it touches a pad, the pad is entered in the destination list; the loader's screen has a text box to name it.
- **Sending**: open the loader, pick a destination pad in the drop-down. The screen says whether the rocket can fly there (green) or why not (red). With `cargoRocket.launchOnSelect = true` (default) picking a possible destination starts the 10 s countdown at once, otherwise press Launch.
- **Route rules** (`CargoRoute`): the pad must be on a launchable dimension; the target must be a landable planet that is not disabled and not above the rocket's tier. Fuel: 3000 mB base, + distance/64 on the same dimension, +1000 other dimension of the same planet, +4000 other planet, +12000 other solar system; a third with efficient fuel. More than the tank holds = too far; more than it holds now = not enough fuel.
- **Arrival**: the rocket leaves the atmosphere, travels (10 s, 30 s to another dimension), and comes down onto the target pad. The loader there empties the rocket's cargo into its slots.
