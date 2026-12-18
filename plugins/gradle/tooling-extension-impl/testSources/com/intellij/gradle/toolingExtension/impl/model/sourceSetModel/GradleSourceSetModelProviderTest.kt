// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.gradle.toolingExtension.impl.model.sourceSetModel

import com.intellij.gradle.toolingExtension.GradleToolingExtensionProperties.ISOLATED_PROJECTS_ENABLED_PROPERTY_KEY
import com.intellij.gradle.toolingExtension.GradleToolingExtensionProperties.PARALLEL_MODEL_FETCH_PROPERTY_KEY
import com.intellij.gradle.toolingExtension.impl.model.warmUp.GradleTaskWarmUpRequest
import com.intellij.gradle.toolingExtension.impl.modelAction.TestBuildController
import com.intellij.gradle.toolingExtension.impl.modelAction.TestBuildController.TestModelRequest
import com.intellij.gradle.toolingExtension.impl.modelAction.TestConsumedModel
import com.intellij.gradle.toolingExtension.impl.modelAction.TestModelConsumer
import com.intellij.testFramework.common.mock.notImplemented
import org.gradle.tooling.model.BuildIdentifier
import org.gradle.tooling.model.gradle.BasicGradleProject
import org.gradle.tooling.model.gradle.GradleBuild
import org.gradle.tooling.model.internal.ImmutableDomainObjectSet
import org.jetbrains.plugins.gradle.model.GradleSourceSetModel
import org.junit.jupiter.api.Test
import java.io.File

class GradleSourceSetModelProviderTest {

  @Test
  fun `source set model runs sequentially when parallel model fetch is enabled without isolated projects`() {
    withSystemProperties(
      PARALLEL_MODEL_FETCH_PROPERTY_KEY to "true",
      ISOLATED_PROJECTS_ENABLED_PROPERTY_KEY to "false",
    ) {
      assertPopulateModels(expectParallel = false)
    }
  }

  @Test
  fun `source set model runs sequentially when isolated projects property is unset`() {
    withSystemProperties(
      PARALLEL_MODEL_FETCH_PROPERTY_KEY to "true",
      ISOLATED_PROJECTS_ENABLED_PROPERTY_KEY to null,
    ) {
      assertPopulateModels(expectParallel = false)
    }
  }

  @Test
  fun `source set model runs in parallel when parallel model fetch and isolated projects are enabled`() {
    withSystemProperties(
      PARALLEL_MODEL_FETCH_PROPERTY_KEY to "true",
      ISOLATED_PROJECTS_ENABLED_PROPERTY_KEY to "true",
    ) {
      assertPopulateModels(expectParallel = true)
    }
  }

  @Test
  fun `source set model runs sequentially when parallel model fetch is disabled even with isolated projects`() {
    withSystemProperties(
      PARALLEL_MODEL_FETCH_PROPERTY_KEY to "false",
      ISOLATED_PROJECTS_ENABLED_PROPERTY_KEY to "true",
    ) {
      assertPopulateModels(expectParallel = false)
    }
  }

  private fun assertPopulateModels(expectParallel: Boolean) {
    val rootProject = MockGradleProject("root")
    val subProject = MockGradleProject("sub-project", rootProject)
    val projectModels = listOf(rootProject, subProject)
    val buildModel = MockGradleBuild(rootProject, projectModels)

    val warmUpModels = projectModels.map { it to object : GradleTaskWarmUpRequest {} }
    val sourceSetModels = projectModels.map { it to DefaultGradleSourceSetModel() }
    val buildController = TestBuildController().apply {
      registerModels(GradleTaskWarmUpRequest::class.java, warmUpModels)
      registerModels(GradleSourceSetModel::class.java, sourceSetModels)
    }
    val modelConsumer = TestModelConsumer()

    GradleSourceSetModelProvider().populateModels(buildController, listOf(buildModel), modelConsumer)

    if (expectParallel) {
      buildController.assertRunActions(projectModels.size, projectModels.size)
    }
    else {
      buildController.assertNoRunActions()
    }
    buildController.assertModelRequests(
      projectModels.map { TestModelRequest(it, GradleTaskWarmUpRequest::class.java) } +
      projectModels.map { TestModelRequest(it, GradleSourceSetModel::class.java) }
    )
    modelConsumer.assertNoBuildModels()
    modelConsumer.assertProjectModels(
      sourceSetModels.map { (project, model) -> TestConsumedModel(project, model, GradleSourceSetModel::class.java) }
    )
  }

  private fun withSystemProperties(vararg properties: Pair<String, String?>, action: () -> Unit) {
    val previous = properties.map { (key, _) -> key to System.getProperty(key) }
    try {
      for ((key, value) in properties) {
        if (value == null) System.clearProperty(key) else System.setProperty(key, value)
      }
      action()
    }
    finally {
      for ((key, value) in previous) {
        if (value == null) System.clearProperty(key) else System.setProperty(key, value)
      }
    }
  }

  private class MockGradleBuild(
    private val rootProject: MockGradleProject,
    private val projects: Collection<MockGradleProject>,
    private val buildRootDir: File = rootProject.projectDirectory,
  ) : GradleBuild by notImplemented(GradleBuild::class.java) {
    override fun getRootProject() = rootProject
    override fun getProjects() = ImmutableDomainObjectSet.of(projects)!!
    override fun getBuildIdentifier() = BuildIdentifier { buildRootDir }
    override fun toString(): String = rootProject.name
  }

  private class MockGradleProject(
    private val name: String,
    private val parent: MockGradleProject? = null,
    private val projectDirectory: File = File(name),
  ) : BasicGradleProject by notImplemented(BasicGradleProject::class.java) {
    private val children = ArrayList<MockGradleProject>()

    override fun getName() = name
    override fun getParent() = parent
    override fun getChildren() = ImmutableDomainObjectSet.of(children)!!
    override fun getProjectDirectory() = projectDirectory
    override fun toString(): String = name

    init {
      parent?.children?.add(this)
    }
  }
}
