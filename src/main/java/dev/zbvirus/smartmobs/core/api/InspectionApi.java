package dev.zbvirus.smartmobs.core.api;

import java.util.Optional;

/** Read-only inspection boundary for commands and debugging. */
public interface InspectionApi {
	Optional<MobInspection> inspect(EntityRef entity);

	RuntimeStats stats();

	/** Returns an explanation snapshot for the entity when available. */
	default Optional<MobWhy> explain(EntityRef entity) {
		return Optional.empty();
	}

	/** Returns a group/pack explanation snapshot for the entity when available. */
	default Optional<GroupWhy> explainGroup(EntityRef entity) {
		return Optional.empty();
	}
}
