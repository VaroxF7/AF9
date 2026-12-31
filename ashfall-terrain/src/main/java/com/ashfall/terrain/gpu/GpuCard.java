package com.ashfall.terrain.gpu;

import java.util.Locale;

/**
 * A graphics card (or graphics unit inside a processor) as its OpenCL driver describes it, and how strong it is for this work: the terrain is calculated in 64-bit
 * numbers, which game cards do at a small share of their 32-bit speed, and that share differs from maker to maker.
 *
 * @param units     compute units (NVIDIA counts blocks of 128 lanes, AMD and Intel smaller ones)
 * @param ownMemory false for graphics inside a processor, which share its memory and its power
 * @param doubles   whether it calculates in 64 bit at all; without that it cannot repeat the terrain exactly
 */
public record GpuCard(String name, Maker maker, int units, int megahertz, long memoryMb, boolean ownMemory, boolean doubles) implements Comparable<GpuCard> {

    public enum Maker {
        /** 128 lanes a unit, 64 bit at a 64th. Its driver waits for a result by spinning, which takes a whole processor core away from the workers. */
        NVIDIA(2, true),
        /** 64 lanes a unit, 64 bit at a 16th. Its driver sleeps while it waits. */
        AMD(4, false),
        INTEL(1, false),
        OTHER(1, false);

        /** 64-bit results per unit and clock */
        final int doublesPerUnit;
        /** wait for results ourselves, asleep, instead of inside the driver */
        final boolean driverSpins;

        Maker(int doublesPerUnit, boolean driverSpins) {
            this.doublesPerUnit = doublesPerUnit;
            this.driverSpins = driverSpins;
        }

        /** by the number the maker has on the PCI bus, or by the name where a driver reports something else */
        static Maker of(int vendorId, String vendor) {
            String name = vendor.toLowerCase(Locale.ROOT);
            if (vendorId == 0x10DE || name.contains("nvidia")) return NVIDIA;
            if (vendorId == 0x1002 || vendorId == 0x1022 || name.contains("advanced micro devices") || name.equals("amd")) return AMD;
            if (vendorId == 0x8086 || name.contains("intel")) return INTEL;
            return OTHER;
        }
    }

    /** 64-bit results a second, in millions; only good for choosing between cards */
    long strength() {
        return (long) this.units * this.megahertz * this.maker.doublesPerUnit;
    }

    /** The better card first: one that can do the work, then one with memory of its own (the graphics inside the processor heats up what the CPU threads need), then the stronger one. */
    @Override
    public int compareTo(GpuCard other) {
        if (this.doubles != other.doubles) return this.doubles ? -1 : 1;
        if (this.ownMemory != other.ownMemory) return this.ownMemory ? -1 : 1;
        return Long.compare(other.strength(), this.strength());
    }

    public String describe() {
        return this.name + " (" + (this.maker == Maker.OTHER ? "" : this.maker == Maker.INTEL ? "Intel, " : this.maker + ", ") + this.units + " units, " + this.megahertz + " MHz, " + this.memoryMb + " MB"
                + (this.ownMemory ? "" : ", inside the processor") + (this.doubles ? "" : ", no 64-bit numbers") + ")";
    }
}
