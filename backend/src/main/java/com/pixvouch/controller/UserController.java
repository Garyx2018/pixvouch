package com.pixvouch.controller;

import com.pixvouch.config.OpenApiConfig;
import com.pixvouch.dto.ClientUserResponse;
import com.pixvouch.entity.Role;
import com.pixvouch.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "User directory helper endpoints")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/clients")
    @PreAuthorize("hasAnyRole('DEVELOPER', 'MANAGER')")
    @Operation(summary = "List registered CLIENT users for project assignment", responses = {
            @ApiResponse(responseCode = "200", description = "Client users retrieved"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden for CLIENT role")
    })
    public ResponseEntity<List<ClientUserResponse>> listClients() {
        List<ClientUserResponse> clients = userRepository.findByRoleOrderByFullNameAsc(Role.CLIENT)
                .stream()
                .map(ClientUserResponse::from)
                .toList();
        return ResponseEntity.ok(clients);
    }
}
