// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package com.intellij.openapi.roots

import com.intellij.openapi.application.runWriteActionAndWait
import com.intellij.openapi.module.Module
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.platform.workspace.jps.JpsFileEntitySource
import com.intellij.platform.workspace.jps.JpsImportedEntitySource
import com.intellij.platform.workspace.jps.entities.ContentRootEntity
import com.intellij.platform.workspace.jps.entities.ExcludeUrlEntity
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import com.intellij.platform.workspace.jps.entities.ModuleId
import com.intellij.platform.workspace.jps.entities.modifyModuleEntity
import com.intellij.platform.workspace.storage.EntitySource
import com.intellij.platform.workspace.storage.MutableEntityStorage
import com.intellij.workspaceModel.ide.legacyBridge.findModuleEntity
import com.intellij.testFramework.junit5.TestApplication
import com.intellij.testFramework.rules.ProjectModelExtension
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.jps.model.java.JavaSourceRootType
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@TestApplication
class ContentEntriesInRootModelTest {
  @JvmField
  @RegisterExtension
  val projectModel = ProjectModelExtension()

  lateinit var module: Module

  @BeforeEach
  fun setUp() {
    module = projectModel.createModule()
  }

  @Test
  fun `empty instance`() {
    val rootModel = ModuleRootManager.getInstance(module)
    assertThat(rootModel.contentEntries).isEmpty()
    assertThat(rootModel.module).isSameAs(module)
    assertThat(rootModel.sdk).isNull()
    assertThat(rootModel.isSdkInherited).isFalse()
    val moduleSourceEntry = rootModel.orderEntries.single() as ModuleSourceOrderEntry
    assertThat(moduleSourceEntry.ownerModule).isSameAs(module)

    val model = createModifiableModel(module)
    val entryInModel = model.orderEntries.single() as ModuleSourceOrderEntry
    assertThat(entryInModel.ownerModule).isSameAs(module)
    assertThat(entryInModel.rootModel).isSameAs(model)

    val committed = commitModifiableRootModel(model, assertChanged = false)
    assertThat(committed.contentEntries).isEmpty()
    assertThat(committed.module).isSameAs(module)
    assertThat(committed.sdk).isNull()
  }

  @Test
  fun `add edit remove content folder`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    run {
      val model = createModifiableModel(module)
      val contentEntry = model.addContentEntry(contentRoot)
      assertThat(contentEntry.file).isEqualTo(contentRoot)
      assertThat(contentEntry.url).isEqualTo(contentRoot.url)
      assertThat(contentEntry.sourceFolders).isEmpty()
      assertThat(contentEntry.excludeFolders).isEmpty()
      assertThat(contentEntry.excludePatterns).isEmpty()
      assertThat(contentEntry.isSynthetic).isFalse()
      assertThat(model.contentEntries.single()).isEqualTo(contentEntry)
      assertThat(contentEntry.rootModel.contentRoots.single()).isEqualTo(contentRoot)
      checkContentEntryConsistency(contentEntry)
      val committed = commitModifiableRootModel(model)
      val committedEntry = committed.contentEntries.single()
      assertThat(committedEntry.file).isEqualTo(contentRoot)
      assertThat(committedEntry.url).isEqualTo(contentRoot.url)
      assertThat(committedEntry.rootModel.contentRoots.single()).isEqualTo(contentRoot)
      checkContentEntryConsistency(committedEntry)
    }

    run {
      val model = createModifiableModel(module)
      model.removeContentEntry(model.contentEntries.single())
      val committed = commitModifiableRootModel(model)
      assertThat(committed.contentEntries).isEmpty()
    }
  }

  @Test
  fun `add remove excluded pattern`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    ModuleRootModificationUtil.addContentRoot(module, contentRoot)

    run {
      val model = createModifiableModel(module)
      val entry = model.contentEntries.single()
      entry.addExcludePattern("*.txt")
      checkContentEntryConsistency(entry)
      assertThat(entry.excludePatterns).containsExactly("*.txt")
      val committed = commitModifiableRootModel(model)
      val committedEntry = committed.contentEntries.single()
      assertThat(committedEntry.file).isEqualTo(contentRoot)
      assertThat(committedEntry.excludePatterns).containsExactly("*.txt")
    }
    
    run {
      val model = createModifiableModel(module)
      val entry = model.contentEntries.single()
      entry.addExcludePattern("*.xml")
      entry.removeExcludePattern("*.txt")
      assertThat(entry.excludePatterns).containsExactly("*.xml")
      val committed = commitModifiableRootModel(model)
      assertThat(committed.contentEntries.single().excludePatterns).containsExactly("*.xml")
    }

    run {
      val model = createModifiableModel(module)
      val entry = model.contentEntries.single()
      entry.excludePatterns = listOf("*.js", "*.ts")
      assertThat(entry.excludePatterns).containsExactly("*.js", "*.ts")
      val committed = commitModifiableRootModel(model)
      assertThat(committed.contentEntries.single().excludePatterns).containsExactly("*.js", "*.ts")
    }
  }

  @Test
  fun `add edit remove source folder`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    val srcRoot = projectModel.baseProjectDir.newVirtualDirectory("content/src")
    run {
      val model = createModifiableModel(module)
      val contentEntry = model.addContentEntry(contentRoot)
      val sourceFolder = contentEntry.addSourceFolder(srcRoot, false)
      assertThat(sourceFolder.file).isEqualTo(srcRoot)
      assertThat(sourceFolder.url).isEqualTo(srcRoot.url)
      assertThat(sourceFolder.rootType).isEqualTo(JavaSourceRootType.SOURCE)
      assertThat(sourceFolder.packagePrefix).isEqualTo("")
      assertThat(sourceFolder.isSynthetic).isFalse()
      assertThat(sourceFolder.isTestSource).isFalse()
      assertThat(sourceFolder.contentEntry).isEqualTo(contentEntry)
      assertThat(contentEntry.sourceFolders.single()).isEqualTo(sourceFolder)
      checkContentEntryConsistency(contentEntry)

      val committed = commitModifiableRootModel(model)
      val committedContent = committed.contentEntries.single()
      assertThat(committedContent.file).isEqualTo(contentRoot)
      val committedSource = committedContent.sourceFolders.single()
      assertThat(committedSource.file).isEqualTo(srcRoot)
    }

    run {
      val model = createModifiableModel(module)
      val sourceFolder = model.contentEntries.single().sourceFolders.single()
      sourceFolder.packagePrefix = "foo"
      val committed = commitModifiableRootModel(model)
      val committedSource = committed.contentEntries.single().sourceFolders.single()
      assertThat(committedSource.packagePrefix).isEqualTo("foo")
    }

    run {
      val model = createModifiableModel(module)
      val contentEntry = model.contentEntries.single()
      contentEntry.removeSourceFolder(contentEntry.sourceFolders.single())
      assertThat(contentEntry.sourceFolders).isEmpty()
      val committed = commitModifiableRootModel(model)
      assertThat(committed.contentEntries.single().sourceFolders).isEmpty()
    }
  }

  @Test
  fun `add test source folder`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    val srcRoot = projectModel.baseProjectDir.newVirtualDirectory("content/src")
    val model = createModifiableModel(module)
    val contentEntry = model.addContentEntry(contentRoot)
    val sourceFolder = contentEntry.addSourceFolder(srcRoot, true)
    assertThat(sourceFolder.file).isEqualTo(srcRoot)
    assertThat(sourceFolder.rootType).isEqualTo(JavaSourceRootType.TEST_SOURCE)
    assertThat(sourceFolder.isTestSource).isTrue()
    checkContentEntryConsistency(contentEntry)

    val committed = commitModifiableRootModel(model)
    val committedContent = committed.contentEntries.single()
    assertThat(committedContent.file).isEqualTo(contentRoot)
    val committedSource = committedContent.sourceFolders.single()
    assertThat(committedSource.file).isEqualTo(srcRoot)
  }

  @Test
  fun `add remove excluded folder`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    val excludedRoot1 = projectModel.baseProjectDir.newVirtualDirectory("content/excluded1")
    val excludedRoot2 = projectModel.baseProjectDir.newVirtualDirectory("content/excluded2")
    run {
      val model = createModifiableModel(module)
      val contentEntry = model.addContentEntry(contentRoot)
      val excluded1 = contentEntry.addExcludeFolder(excludedRoot1)
      val excluded2 = contentEntry.addExcludeFolder(excludedRoot2.url)
      assertThat(excluded1.file).isEqualTo(excludedRoot1)
      assertThat(excluded1.url).isEqualTo(excludedRoot1.url)
      assertThat(excluded2.file).isEqualTo(excludedRoot2)
      assertThat(excluded2.url).isEqualTo(excludedRoot2.url)
      assertThat(excluded1.contentEntry).isEqualTo(contentEntry)
      assertThat(excluded2.contentEntry).isEqualTo(contentEntry)
      assertThat(contentEntry.excludeFolders).containsExactly(excluded1, excluded2)

      val committed = commitModifiableRootModel(model)
      val committedEntry = committed.contentEntries.single()
      assertThat(committedEntry.excludeFolderFiles).containsExactly(excludedRoot1, excludedRoot2)
      val (committedExcluded1, committedExcluded2) = committedEntry.excludeFolders
      assertThat(committedExcluded1.contentEntry).isEqualTo(committedEntry)
      assertThat(committedExcluded2.contentEntry).isEqualTo(committedEntry)
    }

    run {
      val model = createModifiableModel(module)
      val contentEntry = model.contentEntries.single()
      val excludeFolder2 = contentEntry.excludeFolders[1]
      contentEntry.removeExcludeFolder(excludedRoot1.url)
      assertThat(contentEntry.excludeFolders).containsExactly(excludeFolder2)
      contentEntry.removeExcludeFolder(excludeFolder2)
      assertThat(contentEntry.excludeFolders).isEmpty()
      val committed = commitModifiableRootModel(model)
      assertThat(committed.contentEntries.single().excludeFolders).isEmpty()
    }
  }

  @Test
  fun `dispose modifiable model`() {
    val model = createModifiableModel(module)
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    model.addContentEntry(contentRoot)
    model.dispose()
    assertThat(ModuleRootManager.getInstance(module).contentEntries).isEmpty()
  }

  @Test
  fun `remove content root before commit`() {
    val model = createModifiableModel(module)
    val contentRoot1 = projectModel.baseProjectDir.newVirtualDirectory("content1")
    val contentRoot2 = projectModel.baseProjectDir.newVirtualDirectory("content2")
    model.addContentEntry(contentRoot1)
    val entry = model.addContentEntry(contentRoot2)
    assertThat(model.contentRoots).containsExactly(contentRoot1, contentRoot2)
    model.removeContentEntry(entry)
    assertThat(model.contentRoots).containsExactly(contentRoot1)
    val committed = commitModifiableRootModel(model)
    assertThat(committed.contentRoots).containsExactly(contentRoot1)
  }

  @Test
  fun clear() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content1")
    ModuleRootModificationUtil.addContentRoot(module, contentRoot)
    val model = createModifiableModel(module)
    model.clear()
    assertThat(model.contentEntries).isEmpty()
    val committed = commitModifiableRootModel(model)
    assertThat(committed.contentEntries).isEmpty()
    val moduleSourceEntry = committed.orderEntries.single() as ModuleSourceOrderEntry
    assertThat(moduleSourceEntry.ownerModule).isSameAs(module)
  }

  @Test
  fun `test source roots are determined correctly for content roots`() {
    val projectDir = projectModel.baseProjectDir
    val firstContentRoot = projectDir.newVirtualDirectory("src")
    val secondContentRoot = projectDir.newVirtualDirectory("src/main")

    val model = createModifiableModel(module)
    var firstContentEntry = model.addContentEntry(firstContentRoot)
    val sourceFolderForFirstContentEntry = projectDir.newVirtualDirectory("src/main/java")
    firstContentEntry.addSourceFolder(firstContentRoot, false)
    firstContentEntry.addSourceFolder(sourceFolderForFirstContentEntry, true)

    var secondContentEntry = model.addContentEntry(secondContentRoot)
    val sourceFolderForSecondContentEntry = projectDir.newVirtualDirectory("src/main/resources")
    secondContentEntry.addSourceFolder(secondContentRoot, false)
    secondContentEntry.addSourceFolder(sourceFolderForSecondContentEntry, true)
    val committed = commitModifiableRootModel(model)

    assertThat(committed.contentEntries.size).isEqualTo(2)
    val sortedContentEntries = committed.contentEntries.sortedBy { it.url }
    firstContentEntry = sortedContentEntries[0]
    assertThat(firstContentEntry.url).isEqualTo(firstContentRoot.url)
    assertThat(firstContentEntry.sourceFolders.map {it.url}).containsExactlyInAnyOrder(firstContentRoot.url,
                                                                                       sourceFolderForFirstContentEntry.url)

    secondContentEntry = sortedContentEntries[1]
    assertThat(secondContentEntry.url).isEqualTo(secondContentRoot.url)
    assertThat(secondContentEntry.sourceFolders.map { it.url }).containsExactlyInAnyOrder(secondContentRoot.url,
                                                                                          sourceFolderForSecondContentEntry.url)
  }

  @Test
  fun `add exclude folder on non-JPS content root uses separate source and survives replaceBySource`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("content")
    val userExcluded = projectModel.baseProjectDir.newVirtualDirectory("content/userExcluded")
    val autoExcluded = projectModel.baseProjectDir.newVirtualDirectory("content/autoExcluded")
    val keptAutoExcluded = projectModel.baseProjectDir.newVirtualDirectory("content/keptAutoExcluded")

    val externalSource = object : EntitySource {}
    val workspaceModel = WorkspaceModel.getInstance(projectModel.project)
    val vfuManager = workspaceModel.getVirtualFileUrlManager()

    runWriteActionAndWait {
      workspaceModel.updateProjectModel("Set non-JPS entity source") { storage ->
        val moduleEntity = module.findModuleEntity(storage)!!
        storage.modifyModuleEntity(moduleEntity) {
          this.entitySource = externalSource
          this.contentRoots = mutableListOf(
            ContentRootEntity(vfuManager.storeAndGet(contentRoot.url), emptyList(), externalSource)
          )
        }
      }
    }

    val model = createModifiableModel(module)
    val entry = model.contentEntries.single()
    entry.addExcludeFolder(userExcluded)
    entry.addExcludeFolder(autoExcluded.url, true)
    commitModifiableRootModel(model)

    val excludesByUrl = workspaceModel.currentSnapshot.resolve(ModuleId(module.name))!!
      .contentRoots.single().excludedUrls.associate { it.url.url to it.entitySource }
    assertThat(excludesByUrl.keys).containsExactlyInAnyOrder(userExcluded.url, autoExcluded.url)
    assertThat(excludesByUrl[autoExcluded.url]).isEqualTo(externalSource)
    assertThat(excludesByUrl[userExcluded.url]).isNotEqualTo(externalSource)
    assertThat(excludesByUrl[userExcluded.url]).isNotInstanceOf(JpsFileEntitySource::class.java)

    val replacement = MutableEntityStorage.create()
    replacement.addEntity(
      ModuleEntity(module.name, emptyList(), externalSource) {
        contentRoots = listOf(
          ContentRootEntity(vfuManager.storeAndGet(contentRoot.url), emptyList(), externalSource) {
            excludedUrls = listOf(ExcludeUrlEntity(vfuManager.storeAndGet(keptAutoExcluded.url), externalSource))
          }
        )
      }
    )

    runWriteActionAndWait {
      workspaceModel.updateProjectModel("Simulate build system resync") { storage ->
        storage.replaceBySource({ it == externalSource }, replacement)
      }
    }

    val remainingUrls = ModuleRootManager.getInstance(module).contentEntries.single().excludeFolderUrls
    assertThat(remainingUrls).containsExactlyInAnyOrder(userExcluded.url, keptAutoExcluded.url)

    val removeModel = createModifiableModel(module)
    assertThat(removeModel.contentEntries.single().removeExcludeFolder(userExcluded.url)).isTrue()
    commitModifiableRootModel(removeModel)
    assertThat(ModuleRootManager.getInstance(module).contentEntries.single().excludeFolderUrls)
      .containsExactly(keptAutoExcluded.url)
  }

  @Test
  fun `add exclude folder on JpsImportedEntitySource unwraps internal file source`() {
    val contentRoot = projectModel.baseProjectDir.newVirtualDirectory("imported")
    val userExcluded = projectModel.baseProjectDir.newVirtualDirectory("imported/userExcluded")
    val autoExcluded = projectModel.baseProjectDir.newVirtualDirectory("imported/autoExcluded")

    val workspaceModel = WorkspaceModel.getInstance(projectModel.project)
    val vfuManager = workspaceModel.getVirtualFileUrlManager()
    val internalFile = workspaceModel.currentSnapshot.resolve(ModuleId(module.name))!!.entitySource as JpsFileEntitySource
    val importedSource = JpsImportedEntitySource(internalFile, "GRADLE", true)

    runWriteActionAndWait {
      workspaceModel.updateProjectModel("Set JpsImportedEntitySource") { storage ->
        val moduleEntity = module.findModuleEntity(storage)!!
        storage.modifyModuleEntity(moduleEntity) {
          this.entitySource = importedSource
          this.contentRoots = mutableListOf(
            ContentRootEntity(vfuManager.storeAndGet(contentRoot.url), emptyList(), importedSource)
          )
        }
      }
    }

    val model = createModifiableModel(module)
    val entry = model.contentEntries.single()
    entry.addExcludeFolder(userExcluded)
    entry.addExcludeFolder(autoExcluded.url, true)
    commitModifiableRootModel(model)

    val excludesByUrl = workspaceModel.currentSnapshot.resolve(ModuleId(module.name))!!
      .contentRoots.single().excludedUrls.associate { it.url.url to it.entitySource }
    assertThat(excludesByUrl[userExcluded.url]).isEqualTo(internalFile)
    assertThat(excludesByUrl[autoExcluded.url]).isEqualTo(importedSource)
  }
}
