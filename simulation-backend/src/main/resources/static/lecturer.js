const lecturerNameEl = document.getElementById("lecturerName");
const lecturerEmailEl = document.getElementById("lecturerEmail");
const logoutButton = document.getElementById("logoutButton");

const statTotalStudents = document.getElementById("statTotalStudents");
const statLastCreated = document.getElementById("statLastCreated");
const statLastFailed = document.getElementById("statLastFailed");

const dropzone = document.getElementById("dropzone");
const fileInput = document.getElementById("fileInput");
const selectedFileBar = document.getElementById("selectedFileBar");
const selectedFileName = document.getElementById("selectedFileName");
const selectedFileSize = document.getElementById("selectedFileSize");
const clearFileBtn = document.getElementById("clearFileBtn");
const bulkUploadForm = document.getElementById("bulkUploadForm");
const uploadBtn = document.getElementById("uploadBtn");
const uploadBtnText = document.getElementById("uploadBtnText");
const uploadSpinner = document.getElementById("uploadSpinner");
const bulkMessage = document.getElementById("bulkMessage");
const downloadTemplateBtn = document.getElementById("downloadTemplateBtn");

const singleStudentForm = document.getElementById("singleStudentForm");
const studentUsername = document.getElementById("studentUsername");
const studentEmail = document.getElementById("studentEmail");
const studentFullName = document.getElementById("studentFullName");
const studentPassword = document.getElementById("studentPassword");
const singleSubmitBtn = document.getElementById("singleSubmitBtn");
const singleSubmitText = document.getElementById("singleSubmitText");
const singleSpinner = document.getElementById("singleSpinner");
const singleMessage = document.getElementById("singleMessage");
const generatedCredBox = document.getElementById("generatedCredBox");
const generatedSinglePassword = document.getElementById("generatedSinglePassword");
const copySinglePasswordBtn = document.getElementById("copySinglePasswordBtn");

const importResultsSection = document.getElementById("importResultsSection");
const reportSummaryPills = document.getElementById("reportSummaryPills");
const importResultsBody = document.getElementById("importResultsBody");
const downloadCredsCsvBtn = document.getElementById("downloadCredsCsvBtn");
const downloadFullCsvBtn = document.getElementById("downloadFullCsvBtn");
const filterTabs = document.querySelectorAll(".filter-tab");

const searchInput = document.getElementById("searchInput");
const refreshStudentsBtn = document.getElementById("refreshStudentsBtn");
const studentsMessage = document.getElementById("studentsMessage");
const studentsTableBody = document.getElementById("studentsTableBody");

let selectedFile = null;
let lastImportReport = null;
let activeFilter = "ALL";
let searchTimer = null;

function clearAuthAndRedirect() {
    sessionStorage.removeItem("accessToken");
    sessionStorage.removeItem("refreshToken");
    sessionStorage.removeItem("tokenType");
    sessionStorage.removeItem("expiresIn");
    sessionStorage.removeItem("userRole");
    sessionStorage.removeItem("username");
    sessionStorage.removeItem("fullName");
    window.location.href = "/";
}

function showBoxMessage(el, text, type) {
    el.textContent = text;
    el.className = `message ${type}`;
    el.hidden = false;
}

function hideBoxMessage(el) {
    el.hidden = true;
    el.textContent = "";
}

async function tryRefreshToken() {
    const refreshToken = sessionStorage.getItem("refreshToken");
    if (!refreshToken) {
        return false;
    }
    try {
        const res = await fetch("/api/auth/refresh", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Accept": "application/json"
            },
            body: JSON.stringify({ refreshToken })
        });
        if (!res.ok) {
            return false;
        }
        const data = await res.json();
        if (!data.accessToken) {
            return false;
        }
        sessionStorage.setItem("accessToken", data.accessToken);
        if (data.refreshToken) {
            sessionStorage.setItem("refreshToken", data.refreshToken);
        }
        return true;
    } catch {
        return false;
    }
}

async function apiFetch(url, options = {}, retried = false) {
    const token = sessionStorage.getItem("accessToken");
    if (!token) {
        clearAuthAndRedirect();
        throw new Error("Session expired");
    }

    const headers = new Headers(options.headers || {});
    headers.set("Authorization", `Bearer ${token}`);

    const response = await fetch(url, { ...options, headers });

    if (response.status === 401 && !retried) {
        const refreshed = await tryRefreshToken();
        if (refreshed) {
            return apiFetch(url, options, true);
        }
        clearAuthAndRedirect();
        throw new Error("Session expired");
    }

    return response;
}

async function parseErrorMessage(response, fallback) {
    const text = await response.text();
    if (!text) {
        return fallback;
    }
    try {
        const parsed = JSON.parse(text);
        return parsed.message || parsed.error || fallback;
    } catch {
        return text;
    }
}

function formatBytes(bytes) {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function formatDate(isoString) {
    if (!isoString) return "—";
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) return isoString;
    return date.toLocaleString(undefined, {
        year: "numeric",
        month: "short",
        day: "numeric",
        hour: "2-digit",
        minute: "2-digit"
    });
}

function setSelectedFile(file) {
    hideBoxMessage(bulkMessage);
    if (!file) {
        selectedFile = null;
        fileInput.value = "";
        selectedFileBar.hidden = true;
        uploadBtn.disabled = true;
        return;
    }

    const lower = file.name.toLowerCase();
    if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls") && !lower.endsWith(".csv")) {
        showBoxMessage(bulkMessage, "Unsupported file format. Please choose an .xlsx, .xls, or .csv file.", "error");
        setSelectedFile(null);
        return;
    }

    selectedFile = file;
    selectedFileName.textContent = file.name;
    selectedFileSize.textContent = `(${formatBytes(file.size)})`;
    selectedFileBar.hidden = false;
    uploadBtn.disabled = false;
}

function csvEscape(value) {
    const str = value == null ? "" : String(value);
    if (/[",\n\r]/.test(str)) {
        return `"${str.replace(/"/g, '""')}"`;
    }
    return str;
}

function downloadCsvFile(filename, headers, rows) {
    const lines = [
        headers.map(csvEscape).join(","),
        ...rows.map((row) => row.map(csvEscape).join(","))
    ];
    const blob = new Blob(["\uFEFF" + lines.join("\r\n")], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
}

async function copyText(text, buttonEl) {
    try {
        await navigator.clipboard.writeText(text);
        const original = buttonEl.textContent;
        buttonEl.textContent = "Copied!";
        setTimeout(() => {
            buttonEl.textContent = original;
        }, 1500);
    } catch {
        // Fallback ignored
    }
}

function renderImportResults() {
    if (!lastImportReport) {
        importResultsSection.hidden = true;
        return;
    }

    importResultsSection.hidden = false;
    statLastCreated.textContent = String(lastImportReport.createdCount);
    statLastFailed.textContent = String(lastImportReport.failedCount);

    reportSummaryPills.textContent = "";
    const pills = [
        { label: `Total: ${lastImportReport.totalRows}`, cls: "pill" },
        { label: `Created: ${lastImportReport.createdCount}`, cls: "pill created" },
        { label: `Failed: ${lastImportReport.failedCount}`, cls: "pill failed" }
    ];
    for (const p of pills) {
        const span = document.createElement("span");
        span.className = p.cls;
        span.textContent = p.label;
        reportSummaryPills.appendChild(span);
    }

    const filtered = lastImportReport.results.filter((row) => {
        if (activeFilter === "ALL") return true;
        return row.status === activeFilter;
    });

    downloadCredsCsvBtn.disabled = lastImportReport.createdCount === 0;
    importResultsBody.textContent = "";

    if (filtered.length === 0) {
        const tr = document.createElement("tr");
        const td = document.createElement("td");
        td.colSpan = 7;
        td.className = "empty-cell";
        td.textContent = "No rows match this filter.";
        tr.appendChild(td);
        importResultsBody.appendChild(tr);
        return;
    }

    for (const row of filtered) {
        const tr = document.createElement("tr");

        const tdRow = document.createElement("td");
        tdRow.textContent = String(row.rowNumber);

        const tdUser = document.createElement("td");
        tdUser.className = "mono";
        tdUser.textContent = row.username || "—";

        const tdEmail = document.createElement("td");
        tdEmail.textContent = row.email || "—";

        const tdName = document.createElement("td");
        tdName.textContent = row.fullName || "—";

        const tdStatus = document.createElement("td");
        const badge = document.createElement("span");
        badge.className = `status-badge ${row.status === "CREATED" ? "created" : "failed"}`;
        badge.textContent = row.status;
        tdStatus.appendChild(badge);

        const tdPw = document.createElement("td");
        if (row.generatedPassword) {
            const wrap = document.createElement("div");
            wrap.className = "pw-cell";
            const code = document.createElement("code");
            code.className = "mono";
            code.textContent = row.generatedPassword;
            const copyBtn = document.createElement("button");
            copyBtn.type = "button";
            copyBtn.className = "btn btn-sm btn-secondary";
            copyBtn.textContent = "Copy";
            copyBtn.addEventListener("click", () => copyText(row.generatedPassword, copyBtn));
            wrap.append(code, copyBtn);
            tdPw.appendChild(wrap);
        } else {
            tdPw.textContent = row.status === "CREATED" ? "(provided in file)" : "—";
        }

        const tdMsg = document.createElement("td");
        tdMsg.textContent = row.message || "";

        tr.append(tdRow, tdUser, tdEmail, tdName, tdStatus, tdPw, tdMsg);
        importResultsBody.appendChild(tr);
    }
}

async function loadStudents(searchTerm = "") {
    hideBoxMessage(studentsMessage);
    const params = searchTerm.trim() ? `?search=${encodeURIComponent(searchTerm.trim())}` : "";

    try {
        const res = await apiFetch(`/api/lecturer/students${params}`, {
            headers: { "Accept": "application/json" }
        });

        if (!res.ok) {
            if (res.status === 403) {
                clearAuthAndRedirect();
                return;
            }
            const err = await parseErrorMessage(res, "Failed to load registered students.");
            showBoxMessage(studentsMessage, err, "error");
            return;
        }

        const students = await res.json();
        if (!searchTerm.trim()) {
            statTotalStudents.textContent = String(students.length);
        }

        studentsTableBody.textContent = "";

        if (students.length === 0) {
            const tr = document.createElement("tr");
            const td = document.createElement("td");
            td.colSpan = 5;
            td.className = "empty-cell";
            td.textContent = searchTerm.trim()
                ? "No students match your search."
                : "No students registered yet. Upload an Excel/CSV file or add a student above.";
            tr.appendChild(td);
            studentsTableBody.appendChild(tr);
            return;
        }

        for (const student of students) {
            const tr = document.createElement("tr");

            const tdUser = document.createElement("td");
            tdUser.className = "mono";
            tdUser.textContent = student.username;

            const tdName = document.createElement("td");
            tdName.textContent = student.fullName || "—";

            const tdEmail = document.createElement("td");
            tdEmail.textContent = student.email;

            const tdCreated = document.createElement("td");
            tdCreated.textContent = formatDate(student.createdAt);

            const tdActions = document.createElement("td");
            tdActions.className = "actions-cell";

            const delBtn = document.createElement("button");
            delBtn.type = "button";
            delBtn.className = "btn btn-sm btn-danger-outline";
            delBtn.textContent = "Delete";
            delBtn.addEventListener("click", () => handleDeleteStudent(student, delBtn));
            tdActions.appendChild(delBtn);

            tr.append(tdUser, tdName, tdEmail, tdCreated, tdActions);
            studentsTableBody.appendChild(tr);
        }
    } catch (error) {
        if (error.message !== "Session expired") {
            showBoxMessage(studentsMessage, "Unable to reach the server.", "error");
        }
    }
}

async function handleDeleteStudent(student, buttonEl) {
    const confirmed = window.confirm(
        `Remove student "${student.username}" (${student.email})? This cannot be undone.`
    );
    if (!confirmed) {
        return;
    }

    buttonEl.disabled = true;
    buttonEl.textContent = "Removing...";
    hideBoxMessage(studentsMessage);

    try {
        const res = await apiFetch(`/api/lecturer/students/${student.id}`, {
            method: "DELETE"
        });
        if (!res.ok) {
            const err = await parseErrorMessage(res, "Could not delete student.");
            showBoxMessage(studentsMessage, err, "error");
            buttonEl.disabled = false;
            buttonEl.textContent = "Delete";
            return;
        }
        await loadStudents(searchInput.value);
    } catch (error) {
        if (error.message !== "Session expired") {
            showBoxMessage(studentsMessage, "Failed to delete student.", "error");
            buttonEl.disabled = false;
            buttonEl.textContent = "Delete";
        }
    }
}

async function verifyLecturerSession() {
    const token = sessionStorage.getItem("accessToken");
    if (!token) {
        clearAuthAndRedirect();
        return false;
    }

    try {
        const res = await apiFetch("/api/auth/me", {
            headers: { "Accept": "application/json" }
        });

        if (!res.ok) {
            clearAuthAndRedirect();
            return false;
        }

        const user = await res.json();
        if (user.role !== "LECTURER") {
            clearAuthAndRedirect();
            return false;
        }

        lecturerNameEl.textContent = user.fullName || user.username;
        lecturerEmailEl.textContent = user.email;
        return true;
    } catch {
        clearAuthAndRedirect();
        return false;
    }
}

// Event listeners
dropzone.addEventListener("click", () => fileInput.click());
dropzone.addEventListener("keydown", (event) => {
    if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        fileInput.click();
    }
});

dropzone.addEventListener("dragover", (event) => {
    event.preventDefault();
    dropzone.classList.add("dragover");
});

dropzone.addEventListener("dragleave", () => {
    dropzone.classList.remove("dragover");
});

dropzone.addEventListener("drop", (event) => {
    event.preventDefault();
    dropzone.classList.remove("dragover");
    const files = event.dataTransfer?.files;
    if (files && files.length > 0) {
        setSelectedFile(files[0]);
    }
});

fileInput.addEventListener("change", () => {
    if (fileInput.files && fileInput.files.length > 0) {
        setSelectedFile(fileInput.files[0]);
    }
});

clearFileBtn.addEventListener("click", () => setSelectedFile(null));

downloadTemplateBtn.addEventListener("click", async () => {
    hideBoxMessage(bulkMessage);
    downloadTemplateBtn.disabled = true;
    try {
        const res = await apiFetch("/api/lecturer/students/template");
        if (!res.ok) {
            const err = await parseErrorMessage(res, "Failed to download template.");
            showBoxMessage(bulkMessage, err, "error");
            return;
        }
        const blob = await res.blob();
        const url = URL.createObjectURL(blob);
        const link = document.createElement("a");
        link.href = url;
        link.download = "student-registration-template.xlsx";
        document.body.appendChild(link);
        link.click();
        link.remove();
        URL.revokeObjectURL(url);
    } catch (error) {
        if (error.message !== "Session expired") {
            showBoxMessage(bulkMessage, "Could not download the Excel template.", "error");
        }
    } finally {
        downloadTemplateBtn.disabled = false;
    }
});

bulkUploadForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!selectedFile) {
        return;
    }

    hideBoxMessage(bulkMessage);
    uploadBtn.disabled = true;
    uploadBtnText.textContent = "Uploading & Registering...";
    uploadSpinner.hidden = false;

    const formData = new FormData();
    formData.append("file", selectedFile);

    try {
        const res = await apiFetch("/api/lecturer/students/import", {
            method: "POST",
            body: formData
        });

        if (!res.ok) {
            const err = await parseErrorMessage(res, `Import failed (${res.status}).`);
            showBoxMessage(bulkMessage, err, "error");
            return;
        }

        const report = await res.json();
        lastImportReport = report;
        activeFilter = "ALL";
        filterTabs.forEach((tab) => tab.classList.toggle("active", tab.dataset.filter === "ALL"));
        renderImportResults();

        const summaryType = report.createdCount > 0 ? "success" : "error";
        showBoxMessage(
            bulkMessage,
            `Processed ${report.totalRows} rows: ${report.createdCount} registered, ${report.failedCount} failed.`,
            summaryType
        );

        setSelectedFile(null);
        await loadStudents(searchInput.value);
    } catch (error) {
        if (error.message !== "Session expired") {
            showBoxMessage(bulkMessage, "Upload failed. Please check your connection and try again.", "error");
        }
    } finally {
        uploadBtnText.textContent = "Upload & Register Students";
        uploadSpinner.hidden = true;
        uploadBtn.disabled = !selectedFile;
    }
});

singleStudentForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    hideBoxMessage(singleMessage);
    generatedCredBox.hidden = true;

    singleSubmitBtn.disabled = true;
    singleSubmitText.textContent = "Registering...";
    singleSpinner.hidden = false;

    const payload = {
        username: studentUsername.value.trim(),
        email: studentEmail.value.trim(),
        fullName: studentFullName.value.trim(),
        password: studentPassword.value
    };

    try {
        const res = await apiFetch("/api/lecturer/students", {
            method: "POST",
            headers: {
                "Content-Type": "application/json",
                "Accept": "application/json"
            },
            body: JSON.stringify(payload)
        });

        if (!res.ok) {
            const err = await parseErrorMessage(res, `Registration failed (${res.status}).`);
            showBoxMessage(singleMessage, err, "error");
            return;
        }

        const created = await res.json();
        showBoxMessage(
            singleMessage,
            `Student "${created.username}" registered successfully.`,
            "success"
        );

        if (created.generatedPassword) {
            generatedSinglePassword.textContent = created.generatedPassword;
            generatedCredBox.hidden = false;
        }

        singleStudentForm.reset();
        await loadStudents(searchInput.value);
    } catch (error) {
        if (error.message !== "Session expired") {
            showBoxMessage(singleMessage, "Could not register student.", "error");
        }
    } finally {
        singleSubmitBtn.disabled = false;
        singleSubmitText.textContent = "Register Student";
        singleSpinner.hidden = true;
    }
});

copySinglePasswordBtn.addEventListener("click", () => {
    copyText(generatedSinglePassword.textContent, copySinglePasswordBtn);
});

filterTabs.forEach((tab) => {
    tab.addEventListener("click", () => {
        activeFilter = tab.dataset.filter;
        filterTabs.forEach((t) => t.classList.toggle("active", t === tab));
        renderImportResults();
    });
});

downloadCredsCsvBtn.addEventListener("click", () => {
    if (!lastImportReport) return;
    const createdRows = lastImportReport.results
        .filter((r) => r.status === "CREATED")
        .map((r) => [
            r.username,
            r.email,
            r.fullName || "",
            r.generatedPassword || "(provided in uploaded file)",
            r.message
        ]);

    downloadCsvFile(
        "registered-student-credentials.csv",
        ["username", "email", "fullName", "password", "note"],
        createdRows
    );
});

downloadFullCsvBtn.addEventListener("click", () => {
    if (!lastImportReport) return;
    const allRows = lastImportReport.results.map((r) => [
        r.rowNumber,
        r.username,
        r.email,
        r.fullName || "",
        r.status,
        r.generatedPassword || "",
        r.message
    ]);

    downloadCsvFile(
        "student-import-full-report.csv",
        ["rowNumber", "username", "email", "fullName", "status", "generatedPassword", "message"],
        allRows
    );
});

searchInput.addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
        loadStudents(searchInput.value);
    }, 250);
});

refreshStudentsBtn.addEventListener("click", () => loadStudents(searchInput.value));

logoutButton.addEventListener("click", async () => {
    const refreshToken = sessionStorage.getItem("refreshToken");
    const accessToken = sessionStorage.getItem("accessToken");
    if (refreshToken && accessToken) {
        try {
            await fetch("/api/auth/logout", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json",
                    "Authorization": `Bearer ${accessToken}`
                },
                body: JSON.stringify({ refreshToken })
            });
        } catch {
            // Proceed with local sign-out
        }
    }
    clearAuthAndRedirect();
});

// Initialize portal
(async () => {
    const ok = await verifyLecturerSession();
    if (ok) {
        await loadStudents();
    }
})();
