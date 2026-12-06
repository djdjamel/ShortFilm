package com.shortfilm.domain.usecase

import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.repository.ProjectRepository
import javax.inject.Inject

class CreateProjectFromTemplateUseCase @Inject constructor(
    private val projectRepository: ProjectRepository
) {
    suspend operator fun invoke(
        templateId: String,
        customTitle: String? = null,
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): AppResult<String> {
        return projectRepository.createProject(
            templateId = templateId,
            customTitle = customTitle?.trim()?.takeIf { it.isNotEmpty() },
            experienceMode = experienceMode,
            renderProfile = renderProfile,
            aspectRatio = aspectRatio
        )
    }
}
