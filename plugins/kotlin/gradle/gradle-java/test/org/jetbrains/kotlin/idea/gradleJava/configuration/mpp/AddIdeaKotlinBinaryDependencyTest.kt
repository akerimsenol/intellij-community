// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package org.jetbrains.kotlin.idea.gradleJava.configuration.mpp

import com.intellij.openapi.externalSystem.model.DataNode
import com.intellij.openapi.externalSystem.model.ProjectKeys
import com.intellij.openapi.externalSystem.model.project.LibraryDependencyData
import com.intellij.openapi.externalSystem.model.project.LibraryLevel
import com.intellij.openapi.externalSystem.model.project.LibraryPathType
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectData
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinBinaryCoordinates
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinClasspath
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinResolvedBinaryDependency
import org.jetbrains.plugins.gradle.model.data.GradleSourceSetData
import org.jetbrains.plugins.gradle.util.GradleConstants
import org.junit.Assert.assertEquals
import kotlin.test.Test

class AddIdeaKotlinBinaryDependencyTest {

    @Test
    fun `linkProjectLibrary preserves PROJECT level when extension replaces binary roots after addDependency`() {
        val projectData = ProjectData(GradleConstants.SYSTEM_ID, "testProject", "/project", "/project")
        val projectDataNode = DataNode(ProjectKeys.PROJECT, projectData, null)
        val coordinates = IdeaKotlinBinaryCoordinates("com.example", "shared-aar", "1.0.0")

        fun populateSourceSet(moduleName: String): DataNode<out LibraryDependencyData> {
            val moduleData = ModuleData(
                "testProject:$moduleName",
                GradleConstants.SYSTEM_ID,
                "JAVA_MODULE",
                moduleName,
                "/project/$moduleName",
                "/project/$moduleName",
            )
            val moduleDataNode = projectDataNode.createChild(ProjectKeys.MODULE, moduleData)
            val sourceSetData = GradleSourceSetData(
                "testProject:$moduleName:androidMain",
                "testProject:$moduleName:androidMain",
                "testProject.$moduleName.androidMain",
                "/project/$moduleName",
                "/project/$moduleName",
            )
            val sourceSetDataNode = moduleDataNode.createChild(GradleSourceSetData.KEY, sourceSetData)
            val dependency = IdeaKotlinResolvedBinaryDependency(
                binaryType = "KOTLIN_COMPILE",
                classpath = IdeaKotlinClasspath(),
                coordinates = coordinates,
            )

            val dependencyNode = sourceSetDataNode.addDependency(dependency)!!
            // Initial pre-extension root (e.g. raw .aar path before afterPopulateSourceSetDependencies runs)
            dependencyNode.data.target.addPath(LibraryPathType.BINARY, "/gradle/caches/shared-aar-1.0.0.aar")

            // Simulate KotlinMppGradleProjectResolverExtension.afterPopulateSourceSetDependencies replacing
            // the raw .aar binary root with extracted Android library roots.
            dependencyNode.data.target.forgetAllPaths()
            dependencyNode.data.target.addPath(LibraryPathType.BINARY, "/extracted/AndroidManifest.xml")
            dependencyNode.data.target.addPath(LibraryPathType.BINARY, "/extracted/res")
            dependencyNode.data.target.addPath(LibraryPathType.BINARY, "/extracted/jars/classes.jar")

            sourceSetDataNode.linkProjectLibrary(dependency)
            return dependencyNode
        }

        val firstNode = populateSourceSet("kmpLib1")
        val secondNode = populateSourceSet("kmpLib2")

        assertEquals(LibraryLevel.PROJECT, firstNode.data.level)
        assertEquals(LibraryLevel.PROJECT, secondNode.data.level)
    }

    @Test
    fun `linkProjectLibrary demotes to MODULE level when final binary roots differ across source sets`() {
        val projectData = ProjectData(GradleConstants.SYSTEM_ID, "testProject", "/project", "/project")
        val projectDataNode = DataNode(ProjectKeys.PROJECT, projectData, null)
        val coordinates = IdeaKotlinBinaryCoordinates("com.example", "multi-artifact", "1.0.0")

        fun populateSourceSet(moduleName: String, finalBinaryPath: String): DataNode<out LibraryDependencyData> {
            val moduleData = ModuleData(
                "testProject:$moduleName",
                GradleConstants.SYSTEM_ID,
                "JAVA_MODULE",
                moduleName,
                "/project/$moduleName",
                "/project/$moduleName",
            )
            val moduleDataNode = projectDataNode.createChild(ProjectKeys.MODULE, moduleData)
            val sourceSetData = GradleSourceSetData(
                "testProject:$moduleName:main",
                "testProject:$moduleName:main",
                "testProject.$moduleName.main",
                "/project/$moduleName",
                "/project/$moduleName",
            )
            val sourceSetDataNode = moduleDataNode.createChild(GradleSourceSetData.KEY, sourceSetData)
            val dependency = IdeaKotlinResolvedBinaryDependency(
                binaryType = "KOTLIN_COMPILE",
                classpath = IdeaKotlinClasspath(),
                coordinates = coordinates,
            )

            val dependencyNode = sourceSetDataNode.addDependency(dependency)!!
            dependencyNode.data.target.addPath(LibraryPathType.BINARY, finalBinaryPath)
            sourceSetDataNode.linkProjectLibrary(dependency)
            return dependencyNode
        }

        val firstNode = populateSourceSet("kmpLib1", "/extracted/variantA/classes.jar")
        val secondNode = populateSourceSet("kmpLib2", "/extracted/variantB/classes.jar")

        assertEquals(LibraryLevel.PROJECT, firstNode.data.level)
        assertEquals(LibraryLevel.MODULE, secondNode.data.level)
    }
}
