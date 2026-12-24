package dev.zbvirus.smartmobs.core.api;

import java.util.Optional;

/** Read-only inspection boundary for commands and debugging. */
public interface InspectionApi {
	Optional<MobInspection> inspect(EntityRef entity);

	RuntimeStats stats();
}
