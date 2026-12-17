// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.dependencySubsitution

import com.intellij.externalSystem.setLibraryCoordinates
import com.intellij.externalSystem.setModuleCoordinates
import com.intellij.java.impl.dependencySubstitution.LibraryMavenCoordinateEntity
import com.intellij.java.impl.dependencySubstitution.ModuleMavenCoordinateEntity
import com.intellij.java.impl.dependencySubstitution.mavenCoordinates
import com.intellij.java.library.MavenCoordinates
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.project.LibraryData
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectId
import com.intellij.openapi.externalSystem.service.project.IdeModifiableModelsProvider
import com.intellij.openapi.externalSystem.service.project.IdeModifiableModelsProviderImpl
import com.intellij.openapi.roots.libraries.Library
import com.intellij.openapi.roots.libraries.LibraryTablesRegistrar
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.platform.backend.workspace.WorkspaceModelChangeListener
import com.intellij.platform.backend.workspace.WorkspaceModelTopics
import com.intellij.platform.workspace.jps.entities.LibraryEntity
import com.intellij.platform.workspace.jps.entities.LibraryId
import com.intellij.platform.workspace.jps.entities.LibraryTableId
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import com.intellij.platform.workspace.jps.entities.ModuleId
import com.intellij.platform.workspace.storage.VersionedStorageChange
import com.intellij.testFramework.HeavyPlatformTestCase

class JavaBridgeCoordinateContributorTest : HeavyPlatformTestCase() {

  fun `test unchanged library coordinates do not modify library`() {
    val library = createProjectLibrary("library")
    val libraryData = libraryData("library", "1.0")
    applyChanges { setLibraryCoordinates(library, libraryData) }

    val changes = collectWorkspaceModelChanges {
      applyChanges { setLibraryCoordinates(library, libraryData("library", "1.0")) }
    }

    assertEmpty(changes.flatMap { it.getChanges(LibraryEntity::class.java) })
    assertEmpty(changes.flatMap { it.getChanges(LibraryMavenCoordinateEntity::class.java) })
    assertEquals(MavenCoordinates("org.example", "library", "1.0"), findLibraryEntity("library").mavenCoordinates?.coordinates)
  }

  fun `test changed library coordinates modify library`() {
    val library = createProjectLibrary("library")
    applyChanges { setLibraryCoordinates(library, libraryData("library", "1.0")) }

    val changes = collectWorkspaceModelChanges {
      applyChanges { setLibraryCoordinates(library, libraryData("library", "2.0")) }
    }

    assertNotEmpty(changes.flatMap { it.getChanges(LibraryMavenCoordinateEntity::class.java) })
    assertEquals(MavenCoordinates("org.example", "library", "2.0"), findLibraryEntity("library").mavenCoordinates?.coordinates)
  }

  fun `test unchanged module coordinates do not modify module`() {
    applyChanges { setModuleCoordinates(module, moduleData("1.0")) }

    val changes = collectWorkspaceModelChanges {
      applyChanges { setModuleCoordinates(module, moduleData("1.0")) }
    }

    assertEmpty(changes.flatMap { it.getChanges(ModuleEntity::class.java) })
    assertEmpty(changes.flatMap { it.getChanges(ModuleMavenCoordinateEntity::class.java) })
    assertEquals(MavenCoordinates("org.example", "module", "1.0"), findModuleEntity().mavenCoordinates?.coordinates)
  }

  fun `test changed module coordinates modify module`() {
    applyChanges { setModuleCoordinates(module, moduleData("1.0")) }

    val changes = collectWorkspaceModelChanges {
      applyChanges { setModuleCoordinates(module, moduleData("2.0")) }
    }

    assertNotEmpty(changes.flatMap { it.getChanges(ModuleMavenCoordinateEntity::class.java) })
    assertEquals(MavenCoordinates("org.example", "module", "2.0"), findModuleEntity().mavenCoordinates?.coordinates)
  }

  private fun createProjectLibrary(name: String): Library {
    return runWriteAction { LibraryTablesRegistrar.getInstance().getLibraryTable(project).createLibrary(name) }
  }

  private fun libraryData(name: String, version: String): LibraryData {
    return LibraryData(TEST_SYSTEM_ID, name).apply {
      setGroup("org.example")
      setArtifactId(name)
      setVersion(version)
    }
  }

  private fun moduleData(version: String): ModuleData {
    val path = project.basePath!!
    return ModuleData(module.name, TEST_SYSTEM_ID, "JAVA_MODULE", module.name, path, path).apply {
      publication = ProjectId("org.example", "module", version)
    }
  }

  private fun applyChanges(action: IdeModifiableModelsProvider.() -> Unit) {
    val modelsProvider = IdeModifiableModelsProviderImpl(project)
    modelsProvider.action()
    runWriteAction { modelsProvider.commit() }
  }

  private fun collectWorkspaceModelChanges(action: () -> Unit): List<VersionedStorageChange> {
    val changes = ArrayList<VersionedStorageChange>()
    val connection = project.messageBus.connect(testRootDisposable)
    connection.subscribe(WorkspaceModelTopics.CHANGED, object : WorkspaceModelChangeListener {
      override fun changed(event: VersionedStorageChange) {
        changes.add(event)
      }
    })
    action()
    connection.disconnect()
    return changes
  }

  private fun findLibraryEntity(name: String): LibraryEntity {
    val libraryId = LibraryId(name, LibraryTableId.ProjectLibraryTableId)
    return WorkspaceModel.getInstance(project).currentSnapshot.resolve(libraryId)!!
  }

  private fun findModuleEntity(): ModuleEntity {
    return WorkspaceModel.getInstance(project).currentSnapshot.resolve(ModuleId(module.name))!!
  }

  companion object {
    private val TEST_SYSTEM_ID = ProjectSystemId("TEST_SYSTEM_ID")
  }
}
