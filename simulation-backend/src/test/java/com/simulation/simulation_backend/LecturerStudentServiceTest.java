package com.simulation.simulation_backend;

import com.simulation.simulation_backend.dto.BulkImportRowResult;
import com.simulation.simulation_backend.dto.BulkStudentImportResponse;
import com.simulation.simulation_backend.dto.RegisterStudentRequest;
import com.simulation.simulation_backend.dto.RegisteredStudentResponse;
import com.simulation.simulation_backend.entity.User;
import com.simulation.simulation_backend.entity.UserRole;
import com.simulation.simulation_backend.repository.RefreshTokenRepository;
import com.simulation.simulation_backend.repository.UserRepository;
import com.simulation.simulation_backend.service.LecturerStudentService;
import com.simulation.simulation_backend.service.PasswordGenerator;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LecturerStudentServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private LecturerStudentService service;

    @BeforeEach
    void setUp() {
        service = new LecturerStudentService(
                userRepository,
                refreshTokenRepository,
                passwordEncoder,
                new PasswordGenerator()
        );
    }

    @Test
    void registerSingleStudentAutoGeneratesStrongPasswordWhenBlank() {
        when(userRepository.existsByUsername("stu100")).thenReturn(false);
        when(userRepository.existsByEmail("stu100@example.edu")).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed-pw");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(42L);
            return u;
        });

        RegisteredStudentResponse response = service.registerStudent(
                new RegisterStudentRequest("stu100", "stu100@example.edu", "Student 100", "")
        );

        assertEquals(42L, response.id());
        assertEquals("stu100", response.username());
        assertEquals(UserRole.STUDENT, response.role());
        assertNotNull(response.generatedPassword());
        assertTrue(response.generatedPassword().length() >= 12);
        verify(passwordEncoder).encode(response.generatedPassword());
    }

    @Test
    void registerSingleStudentUsesProvidedPasswordWhenValid() {
        when(userRepository.existsByUsername("stu101")).thenReturn(false);
        when(userRepository.existsByEmail("stu101@example.edu")).thenReturn(false);
        when(passwordEncoder.encode("CustomStrongPass123!")).thenReturn("hashed-custom");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(43L);
            return u;
        });

        RegisteredStudentResponse response = service.registerStudent(
                new RegisterStudentRequest("stu101", "stu101@example.edu", "Student 101", "CustomStrongPass123!")
        );

        assertNull(response.generatedPassword());
        verify(passwordEncoder).encode("CustomStrongPass123!");
    }

    @Test
    void deleteStudentRejectsDeletingLecturerAccount() {
        User lecturer = new User();
        lecturer.setId(1L);
        lecturer.setRole(UserRole.LECTURER);
        when(userRepository.findById(1L)).thenReturn(Optional.of(lecturer));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteStudent(1L)
        );

        assertEquals(403, ex.getStatusCode().value());
        verify(userRepository, never()).delete(any());
    }

    @Test
    void importExcelFileHandlesValidRowsAutoPasswordsDuplicatesAndValidationErrors() throws Exception {
        byte[] xlsxBytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Students");

            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("username");
            header.createCell(1).setCellValue("email");
            header.createCell(2).setCellValue("fullName");
            header.createCell(3).setCellValue("password");

            // Row 2: valid with custom password
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue(2026001); // numeric student ID!
            r1.createCell(1).setCellValue("alice@uni.edu");
            r1.createCell(2).setCellValue("Alice Smith");
            r1.createCell(3).setCellValue("StrongPassword123!");

            // Row 3: valid with blank password -> auto-generated
            Row r2 = sheet.createRow(2);
            r2.createCell(0).setCellValue("stu2026002");
            r2.createCell(1).setCellValue("bob@uni.edu");
            r2.createCell(2).setCellValue("Bob Jones");
            r2.createCell(3).setCellValue("");

            // Row 4: duplicate username already in DB
            Row r3 = sheet.createRow(3);
            r3.createCell(0).setCellValue("existing_user");
            r3.createCell(1).setCellValue("fresh@uni.edu");
            r3.createCell(2).setCellValue("Existing User");

            // Row 5: duplicate email inside uploaded file
            Row r4 = sheet.createRow(4);
            r4.createCell(0).setCellValue("stu2026004");
            r4.createCell(1).setCellValue("ALICE@uni.edu");
            r4.createCell(2).setCellValue("Duplicate Email");

            // Row 6: invalid short password
            Row r5 = sheet.createRow(5);
            r5.createCell(0).setCellValue("stu2026005");
            r5.createCell(1).setCellValue("shortpw@uni.edu");
            r5.createCell(2).setCellValue("Short Password");
            r5.createCell(3).setCellValue("short");

            wb.write(out);
            xlsxBytes = out.toByteArray();
        }

        when(userRepository.findAllUsernames()).thenReturn(List.of("existing_user"));
        when(userRepository.findAllEmails()).thenReturn(List.of("existing@uni.edu"));
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-hash");
        when(userRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "students.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                xlsxBytes
        );

        BulkStudentImportResponse report = service.importStudents(file);

        assertEquals(5, report.totalRows());
        assertEquals(2, report.createdCount());
        assertEquals(3, report.failedCount());

        BulkImportRowResult row1 = report.results().get(0);
        assertEquals("2026001", row1.username());
        assertEquals("CREATED", row1.status());
        assertNull(row1.generatedPassword());

        BulkImportRowResult row2 = report.results().get(1);
        assertEquals("stu2026002", row2.username());
        assertEquals("CREATED", row2.status());
        assertNotNull(row2.generatedPassword());
        assertTrue(row2.generatedPassword().length() >= 12);

        assertEquals("FAILED", report.results().get(2).status());
        assertEquals("FAILED", report.results().get(3).status());
        assertEquals("FAILED", report.results().get(4).status());
    }

    @Test
    void importCsvFileSupportsQuotedFieldsAndOptionalPasswordColumn() {
        String csv = "\uFEFFStudent ID,Email Address,Student Name\n"
                + "stu301,claire@uni.edu,\"Claire, O'Connor\"\n"
                + "stu302,not-an-email,Bad Email\n";

        when(userRepository.findAllUsernames()).thenReturn(List.of());
        when(userRepository.findAllEmails()).thenReturn(List.of());
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-hash");
        when(userRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "roster.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        BulkStudentImportResponse report = service.importStudents(file);

        assertEquals(2, report.totalRows());
        assertEquals(1, report.createdCount());
        assertEquals(1, report.failedCount());
        assertEquals("Claire, O'Connor", report.results().get(0).fullName());
        assertNotNull(report.results().get(0).generatedPassword());
    }

    @Test
    void generateExcelTemplateProducesValidXlsxWithExpectedHeaders() throws Exception {
        byte[] bytes = service.generateExcelTemplate();
        assertTrue(bytes.length > 0);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertEquals("Students", wb.getSheetAt(0).getSheetName());
            Row header = wb.getSheetAt(0).getRow(0);
            assertEquals("username", header.getCell(0).getStringCellValue());
            assertEquals("email", header.getCell(1).getStringCellValue());
            assertEquals("fullName", header.getCell(2).getStringCellValue());
            assertEquals("password", header.getCell(3).getStringCellValue());
        }
    }
}
