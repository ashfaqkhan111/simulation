package com.simulation.simulation_backend.service;

import com.simulation.simulation_backend.dto.BulkImportRowResult;
import com.simulation.simulation_backend.dto.BulkStudentImportResponse;
import com.simulation.simulation_backend.dto.RegisterStudentRequest;
import com.simulation.simulation_backend.dto.RegisteredStudentResponse;
import com.simulation.simulation_backend.dto.UserResponse;
import com.simulation.simulation_backend.entity.User;
import com.simulation.simulation_backend.entity.UserRole;
import com.simulation.simulation_backend.exception.ResourceNotFoundException;
import com.simulation.simulation_backend.repository.RefreshTokenRepository;
import com.simulation.simulation_backend.repository.UserRepository;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class LecturerStudentService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_IMPORT_ROWS = 10_000;
    private static final int BATCH_SIZE = 100;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordGenerator passwordGenerator;

    public LecturerStudentService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordGenerator = passwordGenerator;
    }

    @Transactional
    public RegisteredStudentResponse registerStudent(RegisterStudentRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
        }

        String username = trimToEmpty(request.username());
        String email = trimToEmpty(request.email());
        String fullName = trimToNull(request.fullName());
        String rawPassword = request.password();

        validateStudentFields(username, email);

        if (userRepository.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }

        String generatedPassword = null;
        String passwordToEncode;
        if (rawPassword == null || rawPassword.isBlank()) {
            generatedPassword = passwordGenerator.generateStrongPassword();
            passwordToEncode = generatedPassword;
        } else {
            if (rawPassword.length() < MIN_PASSWORD_LENGTH) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Password must contain at least " + MIN_PASSWORD_LENGTH + " characters"
                );
            }
            passwordToEncode = rawPassword;
        }

        User student = new User();
        student.setUsername(username);
        student.setEmail(email);
        student.setFullName(fullName);
        student.setRole(UserRole.STUDENT);
        student.setPasswordHash(passwordEncoder.encode(passwordToEncode));

        User saved = userRepository.save(student);

        return new RegisteredStudentResponse(
                saved.getId(),
                saved.getUsername(),
                saved.getEmail(),
                saved.getFullName(),
                saved.getRole(),
                generatedPassword,
                saved.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllStudents(String search) {
        List<User> students = userRepository.findByRoleOrderByCreatedAtDesc(UserRole.STUDENT);
        String query = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";

        return students.stream()
                .filter(student -> query.isEmpty() || matchesQuery(student, query))
                .map(this::toUserResponse)
                .toList();
    }

    @Transactional
    public void deleteStudent(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Student " + id + " not found"));

        if (user.getRole() != UserRole.STUDENT) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Only student accounts can be removed from this portal"
            );
        }

        refreshTokenRepository.deleteAllByUser_Id(id);
        userRepository.delete(user);
    }

    public BulkStudentImportResponse importStudents(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please upload a non-empty Excel (.xlsx, .xls) or CSV (.csv) file");
        }

        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        List<ParsedStudentRow> parsedRows;
        try {
            if (filename.endsWith(".csv")) {
                parsedRows = parseCsvFile(file.getInputStream());
            } else if (filename.endsWith(".xlsx") || filename.endsWith(".xls")) {
                parsedRows = parseExcelFile(file.getInputStream());
            } else {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported file type. Please upload an .xlsx, .xls, or .csv file"
                );
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Could not read the uploaded file. Please verify it is a valid Excel or CSV file."
            );
        }

        if (parsedRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No student rows found in the uploaded file");
        }

        if (parsedRows.size() > MAX_IMPORT_ROWS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "File exceeds the maximum supported limit of " + MAX_IMPORT_ROWS + " rows per upload"
            );
        }

        Set<String> existingUsernames = new HashSet<>();
        for (String existing : userRepository.findAllUsernames()) {
            if (existing != null) {
                existingUsernames.add(existing.toLowerCase(Locale.ROOT));
            }
        }

        Set<String> existingEmails = new HashSet<>();
        for (String existing : userRepository.findAllEmails()) {
            if (existing != null) {
                existingEmails.add(existing.toLowerCase(Locale.ROOT));
            }
        }

        Set<String> seenUsernames = new HashSet<>();
        Set<String> seenEmails = new HashSet<>();

        List<BulkImportRowResult> results = new ArrayList<>(parsedRows.size());
        List<PendingStudent> validQueue = new ArrayList<>();

        for (ParsedStudentRow row : parsedRows) {
            String username = trimToEmpty(row.username());
            String email = trimToEmpty(row.email());
            String fullName = trimToNull(row.fullName());
            String rawPassword = row.password() != null ? row.password().trim() : "";

            String validationError = validateRow(
                    username,
                    email,
                    rawPassword,
                    existingUsernames,
                    existingEmails,
                    seenUsernames,
                    seenEmails
            );

            if (validationError != null) {
                results.add(new BulkImportRowResult(
                        row.rowNumber(),
                        username,
                        email,
                        fullName,
                        "FAILED",
                        null,
                        validationError
                ));
                continue;
            }

            String generatedPassword = null;
            String passwordToEncode;
            if (rawPassword.isEmpty()) {
                generatedPassword = passwordGenerator.generateStrongPassword();
                passwordToEncode = generatedPassword;
            } else {
                passwordToEncode = rawPassword;
            }

            User user = new User();
            user.setUsername(username);
            user.setEmail(email);
            user.setFullName(fullName);
            user.setRole(UserRole.STUDENT);
            user.setPasswordHash(passwordEncoder.encode(passwordToEncode));

            seenUsernames.add(username.toLowerCase(Locale.ROOT));
            seenEmails.add(email.toLowerCase(Locale.ROOT));

            validQueue.add(new PendingStudent(row.rowNumber(), user, generatedPassword));
        }

        int createdCount = 0;
        for (int start = 0; start < validQueue.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, validQueue.size());
            List<PendingStudent> batch = validQueue.subList(start, end);
            List<User> entities = batch.stream().map(PendingStudent::user).toList();

            try {
                userRepository.saveAll(entities);
                for (PendingStudent pending : batch) {
                    createdCount++;
                    String msg = pending.generatedPassword() != null
                            ? "Registered (password auto-generated)"
                            : "Registered successfully";
                    results.add(new BulkImportRowResult(
                            pending.rowNumber(),
                            pending.user().getUsername(),
                            pending.user().getEmail(),
                            pending.user().getFullName(),
                            "CREATED",
                            pending.generatedPassword(),
                            msg
                    ));
                }
            } catch (DataIntegrityViolationException batchEx) {
                // Fall back row-by-row so valid students in this batch still get saved
                for (PendingStudent pending : batch) {
                    try {
                        userRepository.save(pending.user());
                        createdCount++;
                        String msg = pending.generatedPassword() != null
                                ? "Registered (password auto-generated)"
                                : "Registered successfully";
                        results.add(new BulkImportRowResult(
                                pending.rowNumber(),
                                pending.user().getUsername(),
                                pending.user().getEmail(),
                                pending.user().getFullName(),
                                "CREATED",
                                pending.generatedPassword(),
                                msg
                        ));
                    } catch (DataIntegrityViolationException rowEx) {
                        results.add(new BulkImportRowResult(
                                pending.rowNumber(),
                                pending.user().getUsername(),
                                pending.user().getEmail(),
                                pending.user().getFullName(),
                                "FAILED",
                                null,
                                "Username or email already exists"
                        ));
                    }
                }
            }
        }

        results.sort(Comparator.comparingInt(BulkImportRowResult::rowNumber));
        int failedCount = parsedRows.size() - createdCount;

        return new BulkStudentImportResponse(parsedRows.size(), createdCount, failedCount, results);
    }

    public byte[] generateExcelTemplate() {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Students");

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);

            String[] headers = {"username", "email", "fullName", "password"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            Row example1 = sheet.createRow(1);
            example1.createCell(0).setCellValue("stu2026001");
            example1.createCell(1).setCellValue("amina.rahman@university.edu");
            example1.createCell(2).setCellValue("Amina Rahman");
            example1.createCell(3).setCellValue("ChemLab2026!#1");

            Row example2 = sheet.createRow(2);
            example2.createCell(0).setCellValue("stu2026002");
            example2.createCell(1).setCellValue("daniel.okafor@university.edu");
            example2.createCell(2).setCellValue("Daniel Okafor");
            example2.createCell(3).setCellValue("");

            sheet.setColumnWidth(0, 22 * 256);
            sheet.setColumnWidth(1, 34 * 256);
            sheet.setColumnWidth(2, 28 * 256);
            sheet.setColumnWidth(3, 24 * 256);

            Sheet instructions = workbook.createSheet("Instructions");
            String[] lines = {
                    "CHEMLAB Student Bulk Registration Template",
                    "",
                    "1. Keep the header row on the 'Students' sheet: username, email, fullName, password.",
                    "2. username (required): Unique login ID for each student (e.g., student ID or roll number).",
                    "3. email (required): Valid unique email address for each student.",
                    "4. fullName (optional): Student's full name.",
                    "5. password (optional): Must be at least 12 characters if provided. Leave blank to auto-generate a strong password.",
                    "6. Delete the two sample rows before uploading your real student roster.",
                    "7. After uploading, download the Credentials CSV from the Lecturer Portal to share auto-generated passwords."
            };
            for (int i = 0; i < lines.length; i++) {
                Row row = instructions.createRow(i);
                row.createCell(0).setCellValue(lines[i]);
            }
            instructions.setColumnWidth(0, 95 * 256);

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate Excel template", ex);
        }
    }

    private List<ParsedStudentRow> parseExcelFile(InputStream inputStream) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(inputStream)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Excel workbook contains no sheets");
            }

            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            int headerRowIndex = -1;
            ColumnMapping mapping = null;

            for (int r = sheet.getFirstRowNum(); r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isExcelRowBlank(row, formatter, evaluator)) {
                    continue;
                }
                List<String> headerValues = extractExcelRowValues(row, formatter, evaluator);
                mapping = resolveColumnMapping(headerValues);
                headerRowIndex = r;
                break;
            }

            if (mapping == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Excel sheet is empty");
            }

            List<ParsedStudentRow> parsedRows = new ArrayList<>();
            for (int r = headerRowIndex + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isExcelRowBlank(row, formatter, evaluator)) {
                    continue;
                }

                String username = getCellString(row, mapping.usernameCol(), formatter, evaluator);
                String email = getCellString(row, mapping.emailCol(), formatter, evaluator);
                String fullName = mapping.fullNameCol() >= 0
                        ? getCellString(row, mapping.fullNameCol(), formatter, evaluator)
                        : "";
                String password = mapping.passwordCol() >= 0
                        ? getCellString(row, mapping.passwordCol(), formatter, evaluator)
                        : "";

                parsedRows.add(new ParsedStudentRow(r + 1, username, email, fullName, password));
            }

            return parsedRows;
        }
    }

    private List<ParsedStudentRow> parseCsvFile(InputStream inputStream) throws IOException {
        List<ParsedStudentRow> parsedRows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            ColumnMapping mapping = null;
            int lineNumber = 0;
            String line;

            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1 && line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                if (line.isBlank()) {
                    continue;
                }

                List<String> cells = parseCsvLine(line);
                if (cells.stream().allMatch(String::isBlank)) {
                    continue;
                }

                if (mapping == null) {
                    mapping = resolveColumnMapping(cells);
                    continue;
                }

                String username = getListValue(cells, mapping.usernameCol());
                String email = getListValue(cells, mapping.emailCol());
                String fullName = mapping.fullNameCol() >= 0 ? getListValue(cells, mapping.fullNameCol()) : "";
                String password = mapping.passwordCol() >= 0 ? getListValue(cells, mapping.passwordCol()) : "";

                parsedRows.add(new ParsedStudentRow(lineNumber, username, email, fullName, password));
            }
        }
        return parsedRows;
    }

    private ColumnMapping resolveColumnMapping(List<String> headerCells) {
        Map<String, Integer> normalizedIndex = new HashMap<>();
        for (int i = 0; i < headerCells.size(); i++) {
            String normalized = normalizeHeader(headerCells.get(i));
            if (!normalized.isEmpty()) {
                normalizedIndex.putIfAbsent(normalized, i);
            }
        }

        int usernameCol = findColumn(normalizedIndex, "username", "studentid", "regno", "registrationnumber", "login", "id");
        int emailCol = findColumn(normalizedIndex, "email", "emailaddress", "studentemail", "mail");
        int fullNameCol = findColumn(normalizedIndex, "fullname", "name", "studentname");
        int passwordCol = findColumn(normalizedIndex, "password", "pass", "initialpassword", "temppassword");

        if (usernameCol < 0 || emailCol < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Missing required columns. The first row must include 'username' and 'email' headers (optional: 'fullName', 'password')."
            );
        }

        return new ColumnMapping(usernameCol, emailCol, fullNameCol, passwordCol);
    }

    private int findColumn(Map<String, Integer> normalizedIndex, String... aliases) {
        for (String alias : aliases) {
            Integer idx = normalizedIndex.get(alias);
            if (idx != null) {
                return idx;
            }
        }
        return -1;
    }

    private String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString().trim());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        fields.add(current.toString().trim());
        return fields;
    }

    private boolean isExcelRowBlank(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        short lastCellNum = row.getLastCellNum();
        if (lastCellNum <= 0) {
            return true;
        }
        for (int c = 0; c < lastCellNum; c++) {
            String value = getCellString(row, c, formatter, evaluator);
            if (!value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private List<String> extractExcelRowValues(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        short lastCellNum = row.getLastCellNum();
        List<String> values = new ArrayList<>(Math.max(lastCellNum, 0));
        for (int c = 0; c < lastCellNum; c++) {
            values.add(getCellString(row, c, formatter, evaluator));
        }
        return values;
    }

    private String getCellString(Row row, int colIndex, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (colIndex < 0) {
            return "";
        }
        Cell cell = row.getCell(colIndex);
        if (cell == null) {
            return "";
        }
        return formatter.formatCellValue(cell, evaluator).trim();
    }

    private String getListValue(List<String> values, int index) {
        if (index < 0 || index >= values.size()) {
            return "";
        }
        return values.get(index) != null ? values.get(index).trim() : "";
    }

    private String validateRow(
            String username,
            String email,
            String rawPassword,
            Set<String> existingUsernames,
            Set<String> existingEmails,
            Set<String> seenUsernames,
            Set<String> seenEmails) {

        if (username.isEmpty()) {
            return "Username is required";
        }
        if (email.isEmpty() || !EMAIL_PATTERN.matcher(email).matches()) {
            return "A valid email address is required";
        }
        if (!rawPassword.isEmpty() && rawPassword.length() < MIN_PASSWORD_LENGTH) {
            return "Password must be at least " + MIN_PASSWORD_LENGTH + " characters (or leave blank to auto-generate)";
        }

        String normalizedUsername = username.toLowerCase(Locale.ROOT);
        String normalizedEmail = email.toLowerCase(Locale.ROOT);

        if (existingUsernames.contains(normalizedUsername)) {
            return "Username already exists in the system";
        }
        if (existingEmails.contains(normalizedEmail)) {
            return "Email already exists in the system";
        }
        if (seenUsernames.contains(normalizedUsername)) {
            return "Duplicate username within uploaded file";
        }
        if (seenEmails.contains(normalizedEmail)) {
            return "Duplicate email within uploaded file";
        }

        return null;
    }

    private void validateStudentFields(String username, String email) {
        if (username.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username is required");
        }
        if (email.isEmpty() || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid email is required");
        }
    }

    private boolean matchesQuery(User student, String query) {
        if (student.getUsername() != null && student.getUsername().toLowerCase(Locale.ROOT).contains(query)) {
            return true;
        }
        if (student.getEmail() != null && student.getEmail().toLowerCase(Locale.ROOT).contains(query)) {
            return true;
        }
        return student.getFullName() != null && student.getFullName().toLowerCase(Locale.ROOT).contains(query);
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    private String trimToEmpty(String value) {
        return value != null ? value.trim() : "";
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record ColumnMapping(int usernameCol, int emailCol, int fullNameCol, int passwordCol) {}

    private record ParsedStudentRow(int rowNumber, String username, String email, String fullName, String password) {}

    private record PendingStudent(int rowNumber, User user, String generatedPassword) {}
}
