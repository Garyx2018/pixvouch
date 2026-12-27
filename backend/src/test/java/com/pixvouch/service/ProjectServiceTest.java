package com.pixvouch.service;

import com.pixvouch.dto.CreateProjectRequest;
import com.pixvouch.dto.ProjectResponse;
import com.pixvouch.dto.UpdateProjectRequest;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ProjectStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProjectService projectService;

    private User developerUser;
    private User otherDeveloperUser;
    private User managerUser;
    private User clientUser;
    private User otherClientUser;

    private UserPrincipal developerPrincipal;
    private UserPrincipal otherDeveloperPrincipal;
    private UserPrincipal managerPrincipal;
    private UserPrincipal clientPrincipal;
    private UserPrincipal otherClientPrincipal;

    @BeforeEach
    void setUp() {
        developerUser = buildUser(1L, "Dev One", "dev1@pixvouch.dev", Role.DEVELOPER);
        otherDeveloperUser = buildUser(2L, "Dev Two", "dev2@pixvouch.dev", Role.DEVELOPER);
        managerUser = buildUser(3L, "Manager One", "mgr@pixvouch.dev", Role.MANAGER);
        clientUser = buildUser(4L, "Client One", "client1@acme.com", Role.CLIENT);
        otherClientUser = buildUser(5L, "Client Two", "client2@beta.com", Role.CLIENT);

        developerPrincipal = UserPrincipal.from(developerUser);
        otherDeveloperPrincipal = UserPrincipal.from(otherDeveloperUser);
        managerPrincipal = UserPrincipal.from(managerUser);
        clientPrincipal = UserPrincipal.from(clientUser);
        otherClientPrincipal = UserPrincipal.from(otherClientUser);
    }

    @Test
    void createProject_asDeveloperWithoutClient_createsActiveProject() {
        CreateProjectRequest request = new CreateProjectRequest("  Checkout Redesign  ", "  Acme Corp  ", null);

        when(userRepository.findById(1L)).thenReturn(Optional.of(developerUser));
        when(projectRepository.save(any(Project.class))).thenAnswer(invocation -> {
            Project project = invocation.getArgument(0);
            project.setId(100L);
            project.setCreatedAt(Instant.parse("2026-12-27T08:00:00Z"));
            return project;
        });

        ProjectResponse response = projectService.createProject(request, developerPrincipal);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.name()).isEqualTo("Checkout Redesign");
        assertThat(response.clientName()).isEqualTo("Acme Corp");
        assertThat(response.ownerId()).isEqualTo(1L);
        assertThat(response.ownerName()).isEqualTo("Dev One");
        assertThat(response.clientId()).isNull();
        assertThat(response.clientUserName()).isNull();
        assertThat(response.status()).isEqualTo(ProjectStatus.ACTIVE);
    }

    @Test
    void createProject_asManagerWithValidClientId_assignsClient() {
        CreateProjectRequest request = new CreateProjectRequest("Mobile App v2", "Acme Corp", 4L);

        when(userRepository.findById(3L)).thenReturn(Optional.of(managerUser));
        when(userRepository.findById(4L)).thenReturn(Optional.of(clientUser));
        when(projectRepository.save(any(Project.class))).thenAnswer(invocation -> {
            Project project = invocation.getArgument(0);
            project.setId(101L);
            project.setCreatedAt(Instant.now());
            return project;
        });

        ProjectResponse response = projectService.createProject(request, managerPrincipal);

        assertThat(response.ownerId()).isEqualTo(3L);
        assertThat(response.clientId()).isEqualTo(4L);
        assertThat(response.clientUserName()).isEqualTo("Client One");
    }

    @Test
    void createProject_asClient_throwsAccessForbiddenException() {
        CreateProjectRequest request = new CreateProjectRequest("Unauthorized", "Acme", null);

        assertThatThrownBy(() -> projectService.createProject(request, clientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(projectRepository, never()).save(any());
    }

    @Test
    void createProject_whenClientIdDoesNotExist_throwsResourceNotFoundException() {
        CreateProjectRequest request = new CreateProjectRequest("Portal", "Acme", 999L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(developerUser));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.createProject(request, developerPrincipal))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");

        verify(projectRepository, never()).save(any());
    }

    @Test
    void createProject_whenClientIdIsNotClientRole_throwsBadRequestException() {
        CreateProjectRequest request = new CreateProjectRequest("Portal", "Acme", 2L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(developerUser));
        when(userRepository.findById(2L)).thenReturn(Optional.of(otherDeveloperUser));

        assertThatThrownBy(() -> projectService.createProject(request, developerPrincipal))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("CLIENT");

        verify(projectRepository, never()).save(any());
    }

    @Test
    void listProjects_asManager_returnsAllProjects() {
        Project p1 = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        Project p2 = buildProject(11L, "Beta", "Beta Inc", otherDeveloperUser, null);
        when(projectRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(p1, p2));

        List<ProjectResponse> results = projectService.listProjects(managerPrincipal);

        assertThat(results).hasSize(2);
        verify(projectRepository).findAllByOrderByCreatedAtDesc();
    }

    @Test
    void listProjects_asDeveloper_returnsOnlyOwnedProjects() {
        Project owned = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        when(projectRepository.findByOwnerIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(owned));

        List<ProjectResponse> results = projectService.listProjects(developerPrincipal);

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().ownerId()).isEqualTo(1L);
        verify(projectRepository).findByOwnerIdOrderByCreatedAtDesc(1L);
    }

    @Test
    void listProjects_asClient_returnsOnlyAssignedProjects() {
        Project assigned = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        when(projectRepository.findByClientIdOrderByCreatedAtDesc(4L)).thenReturn(List.of(assigned));

        List<ProjectResponse> results = projectService.listProjects(clientPrincipal);

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().clientId()).isEqualTo(4L);
        verify(projectRepository).findByClientIdOrderByCreatedAtDesc(4L);
    }

    @Test
    void getProject_asManager_canViewAnyProject() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        ProjectResponse response = projectService.getProject(10L, managerPrincipal);

        assertThat(response.id()).isEqualTo(10L);
    }

    @Test
    void getProject_asOwningDeveloper_returnsProject() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, null);
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        ProjectResponse response = projectService.getProject(10L, developerPrincipal);

        assertThat(response.id()).isEqualTo(10L);
    }

    @Test
    void getProject_asNonOwningDeveloper_throwsAccessForbiddenException() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, null);
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.getProject(10L, otherDeveloperPrincipal))
                .isInstanceOf(AccessForbiddenException.class);
    }

    @Test
    void getProject_asAssignedClient_returnsProject() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        ProjectResponse response = projectService.getProject(10L, clientPrincipal);

        assertThat(response.id()).isEqualTo(10L);
    }

    @Test
    void getProject_asUnassignedClient_throwsAccessForbiddenException() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.getProject(10L, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);
    }

    @Test
    void getProject_whenNotFound_throwsResourceNotFoundException() {
        when(projectRepository.findWithUsersById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.getProject(404L, managerPrincipal))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateProject_asOwningDeveloper_appliesPartialUpdate() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, clientUser);
        UpdateProjectRequest request = new UpdateProjectRequest("  Alpha Revamped  ", null, null, ProjectStatus.COMPLETED);

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(projectRepository.save(project)).thenReturn(project);

        ProjectResponse response = projectService.updateProject(10L, request, developerPrincipal);

        assertThat(response.name()).isEqualTo("Alpha Revamped");
        assertThat(response.clientName()).isEqualTo("Acme");
        assertThat(response.clientId()).isEqualTo(4L);
        assertThat(response.status()).isEqualTo(ProjectStatus.COMPLETED);
    }

    @Test
    void updateProject_asManager_canUpdateOtherDevelopersProjectAndReassignClient() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, null);
        UpdateProjectRequest request = new UpdateProjectRequest(null, "Beta Corp", 5L, ProjectStatus.ARCHIVED);

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(userRepository.findById(5L)).thenReturn(Optional.of(otherClientUser));
        when(projectRepository.save(project)).thenReturn(project);

        ProjectResponse response = projectService.updateProject(10L, request, managerPrincipal);

        assertThat(response.name()).isEqualTo("Alpha");
        assertThat(response.clientName()).isEqualTo("Beta Corp");
        assertThat(response.clientId()).isEqualTo(5L);
        assertThat(response.clientUserName()).isEqualTo("Client Two");
        assertThat(response.status()).isEqualTo(ProjectStatus.ARCHIVED);
    }

    @Test
    void updateProject_asNonOwningDeveloper_throwsAccessForbiddenException() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, null);
        UpdateProjectRequest request = new UpdateProjectRequest("Hijacked", null, null, null);

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> projectService.updateProject(10L, request, otherDeveloperPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(projectRepository, never()).save(any());
    }

    @Test
    void updateProject_asClient_throwsAccessForbiddenException() {
        UpdateProjectRequest request = new UpdateProjectRequest("Client Edit", null, null, null);

        assertThatThrownBy(() -> projectService.updateProject(10L, request, clientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(projectRepository, never()).findWithUsersById(any());
        verify(projectRepository, never()).save(any());
    }

    @Test
    void updateProject_withNonClientUserAsClientId_throwsBadRequestException() {
        Project project = buildProject(10L, "Alpha", "Acme", developerUser, null);
        UpdateProjectRequest request = new UpdateProjectRequest(null, null, 3L, null);

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(userRepository.findById(3L)).thenReturn(Optional.of(managerUser));

        assertThatThrownBy(() -> projectService.updateProject(10L, request, developerPrincipal))
                .isInstanceOf(BadRequestException.class);

        verify(projectRepository, never()).save(any());
    }

    private User buildUser(Long id, String fullName, String email, Role role) {
        User user = new User(fullName, email, "$2a$10$hash", role);
        user.setId(id);
        user.setCreatedAt(Instant.parse("2026-12-27T07:00:00Z"));
        return user;
    }

    private Project buildProject(Long id, String name, String clientName, User owner, User client) {
        Project project = new Project(name, clientName, owner, client);
        project.setId(id);
        project.setCreatedAt(Instant.parse("2026-12-27T07:30:00Z"));
        return project;
    }
}
