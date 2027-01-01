/**
 * Pure-Java frozen contracts for the Smart Mobs domain core.
 *
 * <p>Nothing in this package may import {@code net.minecraft.*} or Fabric classes.
 * Minecraft adapters implement the service interfaces and translate vanilla state into
 * these immutable snapshots.
 *
 * <p>Pure implementation policies and runtime-free services live in sibling {@code core}
 * packages (for example behaviors, decision, target, group, pack, memory, explain, and
 * profile); this package holds only the immutable contracts and authority/explanation
 * snapshots shared across those layers.
 */
package dev.zbvirus.smartmobs.core.api;
