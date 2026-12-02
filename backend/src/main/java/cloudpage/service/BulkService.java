package cloudpage.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.stereotype.Service;

import cloudpage.dto.BulkDeleteRequestDto;
import cloudpage.dto.BulkItemResultDto;
import cloudpage.dto.BulkMoveRequestDto;
import cloudpage.dto.BulkOperationResponseDto;
import cloudpage.exceptions.FileNotFoundException;
import cloudpage.util.FileUtils;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor 

public class BulkService {

    private final FolderService folderService;
    private final FileService fileService;
    private final TrashService trashService;

//for BULK DELETE 

    public BulkOperationResponseDto bulkDelete(
      String rootPathString, String userId, BulkDeleteRequestDto request) {
    if (request == null || request.getPaths() == null || request.getPaths().isEmpty()) {
      return BulkOperationResponseDto.fromResults(Collections.emptyList());
    }
    List<BulkItemResultDto> results = new ArrayList<>();
    for (String path : request.getPaths()) {
      try {
        deleteSingleItem(rootPathString, userId, path);
        results.add(BulkItemResultDto.ok(path));
      } catch (Exception e) {
        results.add(BulkItemResultDto.error(path, safeMessage(e)));
      }
    }
    return BulkOperationResponseDto.fromResults(results);
  }



  //FOR BULKMOVE

     public BulkOperationResponseDto bulkMove(String rootPathString, BulkMoveRequestDto request) {
    if (request == null
        || request.getSourcePath() == null
        || request.getSourcePath().isEmpty()) {
      return BulkOperationResponseDto.fromResults(Collections.emptyList());
    }
    String destinationFolder =
        request.getDestinationFolder() == null ? "" : request.getDestinationFolder().trim();
    List<BulkItemResultDto> results = new ArrayList<>();
    // Pre-validate destination folder
    try {
      validateDestinationFolder(rootPathString, destinationFolder);
    } catch (Exception e) {
      for (String sourcePath : request.getSourcePath()) {
        results.add(BulkItemResultDto.error(sourcePath, "Invalid destination: " + safeMessage(e)));
      }
      return BulkOperationResponseDto.fromResults(results);
    }
    for (String sourcePath : request.getSourcePath()) {
      try {
        moveSingleItem(rootPathString, sourcePath, destinationFolder);
        results.add(BulkItemResultDto.ok(sourcePath));
      } catch (Exception e) {
        results.add(BulkItemResultDto.error(sourcePath, safeMessage(e)));
      }
    }
    return BulkOperationResponseDto.fromResults(results);
  }
    


//FOR DELETESINGLEITEM

private void deleteSingleItem(String rootPathString, String userId, String relativePath)
      throws IOException {
    if (relativePath == null || relativePath.trim().isEmpty()) {
      throw new IllegalArgumentException("Path cannot be empty");
    }
    Path rootReal = Paths.get(rootPathString).toRealPath().normalize();
    Path target = rootReal.resolve(relativePath).normalize();
    FileUtils.rejectTrashPath(Paths.get(relativePath).normalize());
    FileUtils.validatePath(rootPathString, target);
    if (target.equals(rootReal)) {
      throw new IllegalArgumentException("Cannot delete root folder.");
    }
    if (!Files.exists(target)) {
      throw new FileNotFoundException("Item not found: " + relativePath);
    }
    if (Files.isDirectory(target)) {
      folderService.deleteFolder(rootPathString, relativePath);
    } else {
      trashService.moveToTrash(rootPathString, userId, relativePath);
    }
  }


  //FOR MOVESINGLEITEM

  private void moveSingleItem(
      String rootPathString, String sourceRelativePath, String destinationFolder)
      throws IOException {
    if (sourceRelativePath == null || sourceRelativePath.trim().isEmpty()) {
      throw new IllegalArgumentException("Source path cannot be empty");
    }
    Path rootReal = Paths.get(rootPathString).toRealPath().normalize();
    Path source = rootReal.resolve(sourceRelativePath).normalize();
    FileUtils.rejectTrashPath(Paths.get(sourceRelativePath).normalize());
    FileUtils.validatePath(rootPathString, source);
    if (source.equals(rootReal)) {
      throw new IllegalArgumentException("Cannot move root folder.");
    }
    if (!Files.exists(source)) {
      throw new FileNotFoundException("Item not found: " + sourceRelativePath);
    }
    Path sourceFileName = source.getFileName();
    if (sourceFileName == null) {
      throw new IllegalArgumentException("Invalid source item: " + sourceRelativePath);
    }
    String destinationItemPath =
        destinationFolder.isEmpty()
            ? sourceFileName.toString()
            : destinationFolder + "/" + sourceFileName.toString();
    Path target = rootReal.resolve(destinationItemPath).normalize();
    FileUtils.rejectTrashPath(Paths.get(destinationItemPath).normalize());
    FileUtils.validatePath(rootPathString, target);
    if (Files.isDirectory(source) && target.startsWith(source)) {
      throw new IllegalArgumentException("Cannot move a folder into itself or its subfolder.");
    }
    if (Files.isDirectory(source)) {
      folderService.moveFolder(rootPathString, sourceRelativePath, destinationItemPath);
    } else {
      fileService.moveFile(rootPathString, sourceRelativePath, destinationItemPath);
    }
  }

  
  
  //FOR VALIDATEDESTINATIONFOLDER

  private void validateDestinationFolder(String rootPathString, String destinationFolder)
      throws IOException {
    Path rootReal = Paths.get(rootPathString).toRealPath().normalize();
    Path destPath = rootReal.resolve(destinationFolder).normalize();
    FileUtils.rejectTrashPath(Paths.get(destinationFolder).normalize());
    FileUtils.validatePath(rootPathString, destPath);
    if (!Files.exists(destPath)) {
      throw new FileNotFoundException("Destination folder does not exist: " + destinationFolder);
    }
    if (!Files.isDirectory(destPath)) {
      throw new IllegalArgumentException(
          "Destination path is not a directory: " + destinationFolder);
    }
  }

  private static String safeMessage(Exception e) {
    String message = e.getMessage();
    if (message == null || message.trim().isEmpty()) {
      return e.getClass().getSimpleName();
    }
    return message;
  }
}
