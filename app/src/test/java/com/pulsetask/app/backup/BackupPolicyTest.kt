// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.backup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPolicyTest {

    @Test fun `desactivee - rien vers la sauvegarde du telephone`() {
        assertFalse(BackupPolicy.shouldBackUp(enabledByUser = false, deviceToDeviceTransfer = false))
    }

    @Test fun `activee - sauvegarde normale`() {
        assertTrue(BackupPolicy.shouldBackUp(enabledByUser = true, deviceToDeviceTransfer = false))
    }

    @Test fun `transfert direct vers un nouveau telephone - toujours permis`() {
        assertTrue(BackupPolicy.shouldBackUp(enabledByUser = false, deviceToDeviceTransfer = true))
        assertTrue(BackupPolicy.shouldBackUp(enabledByUser = true, deviceToDeviceTransfer = true))
    }
}
