package io.github.zbvirus.smartmobs.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import org.junit.jupiter.api.Test;

class ReloadCommandTest {
	@Test
	void consoleMayRun() {
		assertTrue(ReloadCommand.mayRun(false, false, PermissionSet.NO_PERMISSIONS));
	}

	@Test
	void singleplayerHostMayRunWithoutPermissions() {
		assertTrue(ReloadCommand.mayRun(true, true, PermissionSet.NO_PERMISSIONS));
	}

	@Test
	void multiplayerOperatorMayRun() {
		assertTrue(ReloadCommand.mayRun(true, false, LevelBasedPermissionSet.GAMEMASTER));
		assertTrue(ReloadCommand.mayRun(true, false, LevelBasedPermissionSet.OWNER));
	}

	@Test
	void multiplayerOrdinaryPlayerIsDenied() {
		assertFalse(ReloadCommand.mayRun(true, false, PermissionSet.NO_PERMISSIONS));
		assertFalse(ReloadCommand.mayRun(true, false, LevelBasedPermissionSet.MODERATOR));
	}
}
