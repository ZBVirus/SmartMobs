package dev.zbvirus.smartmobs.core.api;

/** Read-only runtime services exposed to extensions. */
public interface RuntimeContext {
	SmartMobsConfig config();

	long gameTime();

	RuleSnapshot rules();

	KnowledgeBoard knowledgeBoard();

	PathingService pathing();

	DebugSink debug();
}
