package com.pixvouch.service;

import com.pixvouch.dto.CreateProjectRequest;
import com.pixvouch.dto.ProjectResponse;
import com.pixvouch.dto.UpdateProjectRequest;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;

    public ProjectService(ProjectRepository projectRepository, UserRepository userRepository) {
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public ProjectResponse createProject(CreateProjectRequest request, UserPrincipal currentUser) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to create projects");
        }

        User owner = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));

        User clientUser = request.clientId() != null ? resolveClientUser(request.clientId()) : null;

        Project project = new Project(
                request.name().trim(),
                request.clientName().trim(),
                owner,
                clientUser
        );
        Project savedProject = projectRepository.save(project);
        return ProjectResponse.from(savedProject);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> listProjects(UserPrincipal currentUser) {
        List<Project> projects = switch (currentUser.getRole()) {
            case MANAGER -> projectRepository.findAllByOrderByCreatedAtDesc();
            case DEVELOPER -> projectRepository.findByOwnerIdOrderByCreatedAtDesc(currentUser.getId());
            case CLIENT -> projectRepository.findByClientIdOrderByCreatedAtDesc(currentUser.getId());
        };
        return projects.stream()
                .map(ProjectResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProject(Long projectId, UserPrincipal currentUser) {
        Project project = findProjectOrThrow(projectId);
        assertCanView(project, currentUser);
        return ProjectResponse.from(project);
    }

    @Transactional
    public ProjectResponse updateProject(Long projectId, UpdateProjectRequest request, UserPrincipal currentUser) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to update projects");
        }

        Project project = findProjectOrThrow(projectId);
        assertCanModify(project, currentUser);

        if (request.name() != null) {
            project.setName(request.name().trim());
        }
        if (request.clientName() != null) {
            project.setClientName(request.clientName().trim());
        }
        if (request.clientId() != null) {
            project.setClient(resolveClientUser(request.clientId()));
        }
        if (request.status() != null) {
            project.setStatus(request.status());
        }

        Project savedProject = projectRepository.save(project);
        return ProjectResponse.from(savedProject);
    }

    private Project findProjectOrThrow(Long projectId) {
        return projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));
    }

    private User resolveClientUser(Long clientId) {
        User user = userRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client user not found with id: " + clientId));
        if (user.getRole() != Role.CLIENT) {
            throw new BadRequestException("Assigned clientId must reference a user with role CLIENT");
        }
        return user;
    }

    private void assertCanView(Project project, UserPrincipal currentUser) {
        boolean allowed = switch (currentUser.getRole()) {
            case MANAGER -> true;
            case DEVELOPER -> project.getOwner().getId().equals(currentUser.getId());
            case CLIENT -> project.getClient() != null && project.getClient().getId().equals(currentUser.getId());
        };
        if (!allowed) {
            throw new AccessForbiddenException("You do not have permission to view this project");
        }
    }

    private void assertCanModify(Project project, UserPrincipal currentUser) {
        boolean allowed = switch (currentUser.getRole()) {
            case MANAGER -> true;
            case DEVELOPER -> project.getOwner().getId().equals(currentUser.getId());
            case CLIENT -> false;
        };
        if (!allowed) {
            throw new AccessForbiddenException("You do not have permission to update this project");
        }
    }
}
