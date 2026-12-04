package com.simulation.simulation_backend.controller;

import com.simulation.simulation_backend.dto.BulkStudentImportResponse;
import com.simulation.simulation_backend.dto.RegisterStudentRequest;
import com.simulation.simulation_backend.dto.RegisteredStudentResponse;
import com.simulation.simulation_backend.dto.UserResponse;
import com.simulation.simulation_backend.service.LecturerStudentService;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/lecturer/students")
public class LecturerStudentController {

    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final LecturerStudentService lecturerStudentService;

    public LecturerStudentController(LecturerStudentService lecturerStudentService) {
        this.lecturerStudentService = lecturerStudentService;
    }

    @GetMapping
    public ResponseEntity<List<UserResponse>> getAllStudents(
            @RequestParam(value = "search", required = false) String search) {
        return ResponseEntity.ok(lecturerStudentService.getAllStudents(search));
    }

    @PostMapping
    public ResponseEntity<RegisteredStudentResponse> registerStudent(
            @RequestBody RegisterStudentRequest request) {
        RegisteredStudentResponse created = lecturerStudentService.registerStudent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BulkStudentImportResponse> importStudents(
            @RequestParam("file") MultipartFile file) {
        BulkStudentImportResponse report = lecturerStudentService.importStudents(file);
        return ResponseEntity.ok(report);
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() {
        byte[] templateBytes = lecturerStudentService.generateExcelTemplate();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX_MEDIA_TYPE);
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename("student-registration-template.xlsx")
                        .build()
        );
        headers.setContentLength(templateBytes.length);

        return new ResponseEntity<>(templateBytes, headers, HttpStatus.OK);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteStudent(@PathVariable Long id) {
        lecturerStudentService.deleteStudent(id);
        return ResponseEntity.noContent().build();
    }
}
