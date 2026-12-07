package dev.harmonia.api.registry;

/** Major/minor version of the generated registry contract. */
public record RegistryVersion(int major, int minor) implements Comparable<RegistryVersion> {
    public RegistryVersion {
        if (major < 0 || minor < 0) {
            throw new IllegalArgumentException("registry version values must be non-negative");
        }
    }

    /** Registry versions with the same major number are runtime-compatible. */
    public boolean isCompatibleWith(RegistryVersion supportedVersion) {
        return major == supportedVersion.major;
    }

    @Override
    public int compareTo(RegistryVersion other) {
        int majorComparison = Integer.compare(major, other.major);
        return majorComparison != 0 ? majorComparison : Integer.compare(minor, other.minor);
    }

    @Override
    public String toString() {
        return major + "." + minor;
    }
}
