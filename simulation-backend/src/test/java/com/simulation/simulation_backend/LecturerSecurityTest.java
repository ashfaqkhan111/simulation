package com.simulation.simulation_backend;

import com.simulation.simulation_backend.config.JwtAuthenticationFilter;
import com.simulation.simulation_backend.config.SecurityConfig;
import com.simulation.simulation_backend.controller.LecturerStudentController;
import com.simulation.simulation_backend.controller.UserController;
import com.simulation.simulation_backend.dto.UserResponse;
import com.simulation.simulation_backend.entity.UserRole;
import com.simulation.simulation_backend.service.JwtService;
import com.simulation.simulation_backend.service.LecturerStudentService;
import com.simulation.simulation_backend.service.UserService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {LecturerStudentController.class, UserController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class})
@TestPropertySource(properties = {
        "app.jwt.secret=dGhpcy1pcy1hLXZlcnktc2VjdXJlLXRlc3Qtc2VjcmV0LWtleS0yNTYtYml0cw==",
        "app.jwt.expiration-ms=3600000"
})
class LecturerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private LecturerStudentService lecturerStudentService;

    @MockitoBean
    private UserService userService;

    @Test
    void anonymousUserCannotSelfRegister() throws Exception {
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"selfreg","email":"self@uni.edu","fullName":"Self Reg","password":"StrongPassword123!"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void studentCannotRegisterOtherStudentsOrAccessLecturerPortalApi() throws Exception {
        String studentToken = jwtService.generateToken(10L, "student1", UserRole.STUDENT);

        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"other","email":"other@uni.edu","fullName":"Other","password":"StrongPassword123!"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/lecturer/students")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void lecturerCanAccessLecturerStudentEndpoints() throws Exception {
        String lecturerToken = jwtService.generateToken(1L, "lecturer", UserRole.LECTURER);
        when(lecturerStudentService.getAllStudents(null)).thenReturn(List.of(
                new UserResponse(10L, "stu01", "stu01@uni.edu", "Student One", UserRole.STUDENT, null, null)
        ));
        when(lecturerStudentService.generateExcelTemplate()).thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/lecturer/students")
                        .header("Authorization", "Bearer " + lecturerToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/lecturer/students/template")
                        .header("Authorization", "Bearer " + lecturerToken))
                .andExpect(status().isOk());
    }
}
