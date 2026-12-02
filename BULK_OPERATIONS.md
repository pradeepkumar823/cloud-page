# Bulk Operations API

Backend endpoints for performing bulk **delete** and **move** operations across files and folders in a single request, with per-item result reporting, partial-failure isolation, and root-folder security enforcement.

---

## Table of Contents

- [Implemented Files](#implemented-files)
- [Endpoints Overview](#endpoints-overview)
- [1. Bulk Delete](#1-bulk-delete)
- [2. Bulk Move](#2-bulk-move)
- [Response Contract](#response-contract)
- [Behavior & Security Rules](#behavior--security-rules)
- [Error Handling & Partial Failures](#error-handling--partial-failures)

---

## Implemented Files

| Layer | File | Purpose |
|---|---|---|
| Controller | [`BulkController.java`](backend/src/main/java/cloudpage/controller/BulkController.java) | Exposes `/bulk/delete` and `/bulk/move` REST endpoints |
| Service | [`BulkService.java`](backend/src/main/java/cloudpage/service/BulkService.java) | Handles per-item execution, validation, and error isolation |
| Request DTO | [`BulkDeleteRequestDto.java`](backend/src/main/java/cloudpage/dto/BulkDeleteRequestDto.java) | Holds the list of paths to delete |
| Request DTO | [`BulkMoveRequestDto.java`](backend/src/main/java/cloudpage/dto/BulkMoveRequestDto.java) | Holds source paths and destination folder |
| Response DTO | [`BulkOperationResponseDto.java`](backend/src/main/java/cloudpage/dto/BulkOperationResponseDto.java) | Summarizes `total`, `successCount`, `failedCount`, and `results` |
| Item Result DTO | [`BulkItemResultDto.java`](backend/src/main/java/cloudpage/dto/BulkItemResultDto.java) | Represents per-item `path`, `success`, and optional `error` |

---

## Endpoints Overview

All endpoints resolve the authenticated user via `userService.getCurrentUser()` and restrict every operation to that user's `rootFolderPath`.

| Method(s) | Endpoint | Description |
|---|---|---|
| `POST`, `DELETE` | `/bulk/delete` | Delete multiple files and/or folders |
| `POST` | `/bulk/move` | Move multiple files and/or folders into a destination folder |

---

## 1. Bulk Delete

**Endpoint:** `POST /bulk/delete` or `DELETE /bulk/delete`

Deletes a mixed list of files and folders:
- **Files** are moved to the user's trash via `TrashService.moveToTrash(...)`.
- **Folders** are deleted recursively via `FolderService.deleteFolder(...)`.

### Request Body (`BulkDeleteRequestDto`)

```json
{
  "paths": [
    "documents/old-notes.txt",
    "projects/archive",
    "missing-file.pdf"
  ]
}
```

### Example Response (Partial Failure)

```json
{
  "total": 3,
  "successCount": 2,
  "failedCount": 1,
  "results": [
    {
      "path": "documents/old-notes.txt",
      "success": true
    },
    {
      "path": "projects/archive",
      "success": true
    },
    {
      "path": "missing-file.pdf",
      "success": false,
      "error": "Item not found: missing-file.pdf"
    }
  ]
}
```

---

## 2. Bulk Move

**Endpoint:** `POST /bulk/move`

Moves multiple files and/or folders into an existing destination folder while keeping each item's original filename or folder name.

- **Files** are moved via `FileService.moveFile(...)`.
- **Folders** are moved via `FolderService.moveFolder(...)`.

### Request Body (`BulkMoveRequestDto`)

| Field | Accepted JSON Keys (`@JsonAlias`) | Description |
|---|---|---|
| `sourcePath` | `sourcePath`, `sourcepath`, `source`, `paths` | List of relative file/folder paths to move |
| `destinationFolder` | `destinationFolder`, `destinationfolder`, `targetFolder` | Target directory relative to user root (`""` for root folder) |

```json
{
  "sourcePath": [
    "drafts/report.pdf",
    "temp-folder"
  ],
  "destinationFolder": "documents/2026"
}
```

### Example Response

```json
{
  "total": 2,
  "successCount": 2,
  "failedCount": 0,
  "results": [
    {
      "path": "drafts/report.pdf",
      "success": true
    },
    {
      "path": "temp-folder",
      "success": true
    }
  ]
}
```

If `destinationFolder` does not exist, is not a directory, or fails path validation, all items in `sourcePath` are returned with `success: false` and `"Invalid destination: <reason>"`.

---

## Response Contract

### `BulkOperationResponseDto`

| Field | Type | Description |
|---|---|---|
| `total` | `int` | Total number of requested items |
| `successCount` | `int` | Number of items where `success == true` |
| `failedCount` | `int` | Number of items where `success == false` |
| `results` | `List<BulkItemResultDto>` | Per-item execution results in request order |

### `BulkItemResultDto`

`@JsonInclude(JsonInclude.Include.NON_NULL)` omits `error` on successful items.

| Field | Type | Description |
|---|---|---|
| `path` | `String` | The item path from the request |
| `success` | `boolean` | `true` if the operation succeeded, `false` otherwise |
| `error` | `String` | Failure message when `success` is `false` (omitted when `null`) |

---

## Behavior & Security Rules

Every item is validated individually in `BulkService` before any filesystem action runs:

- **Authenticated User Isolation:** Uses `userService.getCurrentUser().getRootFolderPath()` and `user.getId()`.
- **Path Traversal Prevention:** Resolves paths against the user's real root path and enforces `FileUtils.validatePath(...)`.
- **Trash Protection:** Blocks direct operations on `.trash` paths using `FileUtils.rejectTrashPath(...)`.
- **Root Folder Protection:** Rejects attempts to delete or move the user's root folder itself.
- **Self-Nesting Prevention (Move):** Blocks moving a folder into itself or any of its own subfolders (`Files.isDirectory(source) && target.startsWith(source)`).

---

## Error Handling & Partial Failures

- Empty or `null` request lists return an empty response (`total: 0`, `successCount: 0`, `failedCount: 0`, `results: []`).
- Each item in `bulkDelete` and `bulkMove` runs inside its own `try/catch` block.
- An invalid path, empty path, missing file/folder, or traversal attempt marks only that item as `success: false` without aborting valid items in the same batch.
- Null or blank exception messages fall back to the exception class name via `BulkService.safeMessage(...)`.
