// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package org.jetbrains.plugins.gradle.service.project

import org.jetbrains.plugins.gradle.settings.GradleExecutionSettings
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GradleProjectResolverIsolatedProjectsTest {

  @Test
  fun `reflects gradle properties when no flags are passed`() {
    val settings = GradleExecutionSettings()
    assertFalse(GradleProjectResolver.isIsolatedProjectsEnabled(settings, false))
    assertTrue(GradleProjectResolver.isIsolatedProjectsEnabled(settings, true))
  }

  @Test
  fun `cli flags override gradle properties`() {
    val enabledByFlag = GradleExecutionSettings().apply {
      withArgument("--isolated-projects")
    }
    assertTrue(GradleProjectResolver.isIsolatedProjectsEnabled(enabledByFlag, false))

    val disabledByFlag = GradleExecutionSettings().apply {
      withArgument("--no-isolated-projects")
    }
    assertFalse(GradleProjectResolver.isIsolatedProjectsEnabled(disabledByFlag, true))
  }

  @Test
  fun `cli system properties support both unsafe and stable property names with last flag winning`() {
    val unsafeEnabled = GradleExecutionSettings().apply {
      withArgument("-Dorg.gradle.unsafe.isolated-projects=true")
    }
    assertTrue(GradleProjectResolver.isIsolatedProjectsEnabled(unsafeEnabled, false))

    val stableEnabled = GradleExecutionSettings().apply {
      withArgument("-Dorg.gradle.isolated-projects=true")
    }
    assertTrue(GradleProjectResolver.isIsolatedProjectsEnabled(stableEnabled, false))

    val overriddenFalse = GradleExecutionSettings().apply {
      withArguments("--isolated-projects", "-Dorg.gradle.unsafe.isolated-projects=false")
    }
    assertFalse(GradleProjectResolver.isIsolatedProjectsEnabled(overriddenFalse, true))
  }

  @Test
  fun `jvm options are honored and overridden by cli arguments`() {
    val enabledByJvmArg = GradleExecutionSettings().apply {
      withVmOption("-Dorg.gradle.unsafe.isolated-projects=true")
    }
    assertTrue(GradleProjectResolver.isIsolatedProjectsEnabled(enabledByJvmArg, false))

    val overriddenByCli = GradleExecutionSettings().apply {
      withVmOption("-Dorg.gradle.unsafe.isolated-projects=true")
      withArgument("--no-isolated-projects")
    }
    assertFalse(GradleProjectResolver.isIsolatedProjectsEnabled(overriddenByCli, false))
  }
}
