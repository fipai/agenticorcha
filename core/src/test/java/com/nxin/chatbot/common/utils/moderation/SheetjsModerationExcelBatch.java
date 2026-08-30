package com.nxin.chatbot.common.utils.moderation;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 读取 sheetjs 导出的 Excel（列 {@code question_content}），逐行调用
 * {@link UserContentModerationUtil#moderateUserContent(String, boolean)} 并导出审核结果。
 */
class SheetjsModerationExcelBatch {

    private static final String INPUT_FILE_NAME = "sheetjs (33).xlsx";
    private static final String OUTPUT_FILE_NAME = "sheetjs (33)-moderation-result.xlsx";
    private static final String CONTENT_HEADER = "question_content";

    private static final DataFormatter DATA_FORMATTER = new DataFormatter();

    /**
     * 审核 Excel 中 {@code question_content} 列并写出结果表。
     *
     * @param inputPath    输入 xlsx
     * @param outputPath   输出 xlsx（父目录不存在时会创建）
     * @param strictReview 是否从严审查，与 {@link UserContentModerationUtil#moderateUserContent(String, boolean)} 一致
     */
    static void moderateAndExport(Path inputPath, Path outputPath, boolean strictReview) throws IOException {
        if (!Files.isRegularFile(inputPath)) {
            throw new IOException("输入文件不存在: " + inputPath.toAbsolutePath());
        }
        List<RowInput> rows = readQuestionContents(inputPath);
        writeModerationResult(outputPath, rows, strictReview);
    }

    @Test
    @EnabledIf("inputFileExists")
    void moderateSheetjs33_toResultXlsx() throws IOException {
        Path input = resolveInputPath();
        Path output = input.getParent().resolve(OUTPUT_FILE_NAME);
        moderateAndExport(input, output, true);
        Assertions.assertTrue(Files.isRegularFile(output), "应生成结果文件: " + output);
    }

    static boolean inputFileExists() {
        return Files.isRegularFile(resolveInputPath());
    }

    private static Path resolveInputPath() {
        List<Path> candidates = List.of(
                Path.of(INPUT_FILE_NAME),
                Path.of("..", INPUT_FILE_NAME),
                Path.of("..", "..", INPUT_FILE_NAME)
        );
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate.normalize();
            }
        }
        return Path.of(INPUT_FILE_NAME);
    }

    private static List<RowInput> readQuestionContents(Path inputPath) throws IOException {
        List<RowInput> rows = new ArrayList<>();
        try (InputStream in = Files.newInputStream(inputPath);
             Workbook workbook = WorkbookFactory.create(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) {
                throw new IOException("工作表为空");
            }
            int contentCol = findContentColumn(headerRow);
            int lastRow = sheet.getLastRowNum();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String content = cellText(row.getCell(contentCol));
                if (content.isEmpty()) {
                    continue;
                }
                rows.add(new RowInput(r + 1, content));
            }
        }
        return rows;
    }

    private static int findContentColumn(Row headerRow) {
        short lastCell = headerRow.getLastCellNum();
        if (lastCell < 0) {
            return 0;
        }
        for (int c = 0; c < lastCell; c++) {
            if (CONTENT_HEADER.equals(cellText(headerRow.getCell(c)))) {
                return c;
            }
        }
        return 0;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        String text = DATA_FORMATTER.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    private static void writeModerationResult(Path outputPath, List<RowInput> rows, boolean strictReview)
            throws IOException {
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("moderation");
            String[] headers = {
                    "excel_row",
                    CONTENT_HEADER,
                    "need_filter",
                    "risk_level",
                    "risk_score",
                    "filter_categories",
                    "filter_reason",
                    "matched_keywords"
            };
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                headerRow.createCell(i).setCellValue(headers[i]);
            }
            int outRowIdx = 1;
            for (RowInput rowInput : rows) {
                ModerationResult result = UserContentModerationUtil.moderateUserContent(
                        rowInput.content, strictReview);
                Row row = sheet.createRow(outRowIdx++);
                int col = 0;
                row.createCell(col++).setCellValue(rowInput.excelRow);
                row.createCell(col++).setCellValue(rowInput.content);
                row.createCell(col++).setCellValue(result.isNeedFilter());
                row.createCell(col++).setCellValue(result.getRiskLevel());
                row.createCell(col++).setCellValue(result.getRiskScore());
                row.createCell(col++).setCellValue(result.getFilterCategories());
                row.createCell(col++).setCellValue(result.getFilterReason());
                row.createCell(col).setCellValue(result.getMatchedKeywords());
            }
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }
            try (OutputStream out = Files.newOutputStream(outputPath)) {
                workbook.write(out);
            }
        }
    }

    private record RowInput(int excelRow, String content) {
    }
}
