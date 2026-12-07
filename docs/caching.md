# Fragment caching

Fragment caching is opt-in and disabled by default. A cache entry includes the qualified component
identity, registry version, template digest, effective parameters (including defaults), ordered
slot/children fingerprints, locale, and declared output-affecting context. It never includes source
position or owner-template identity.

Only canonical immutable values are eligible: null, booleans, numbers, strings, enums, temporal
values, arrays, ordered lists, and ordered maps. Register a `CacheKeyEncoder` for a domain type only
when it returns a deterministic value that excludes secrets and request-specific state. Unknown,
mutable, cyclic, or oversized graphs are non-cacheable.

Use finite entry and byte limits. The built-in cache is bounded, uses length-prefixed structural
keys to avoid delimiter ambiguity, and publishes only completed output. Failed or partial renders
must not be stored.

For multitenant applications, put a non-secret tenant partition (or a tenant-scoped cache instance)
in declared output-affecting context whenever output can differ by tenant. Invalidate entries when
the template digest, registry version, locale, authorization-relevant output context, or component
inputs change.
