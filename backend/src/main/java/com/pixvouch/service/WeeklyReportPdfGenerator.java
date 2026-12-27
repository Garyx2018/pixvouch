package com.pixvouch.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.pixvouch.dto.ScreenProgressItem;
import com.pixvouch.dto.WeeklyReportMetrics;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.Project;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class WeeklyReportPdfGenerator {

    private static final Color BRAND_NAVY = new Color(15, 23, 42);
    private static final Color BRAND_INDIGO = new Color(79, 70, 229);
    private static final Color SLATE_MUTED = new Color(100, 116, 139);
    private static final Color SURFACE_LIGHT = new Color(248, 250, 252);
    private static final Color BORDER_LIGHT = new Color(226, 232, 240);
    private static final Color POSITIVE_GREEN = new Color(22, 163, 74);
    private static final Color NEGATIVE_RED = new Color(220, 38, 38);

    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    public byte[] generatePdf(
            Project project,
            LocalDate weekStart,
            LocalDate weekEnd,
            String summaryText,
            WeeklyReportMetrics metrics,
            List<Approval> approvals
    ) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(document, baos);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, Color.WHITE);
            Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, new Color(224, 231, 255));
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, BRAND_NAVY);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, SLATE_MUTED);
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 10, BRAND_NAVY);
            Font kpiValueFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, BRAND_INDIGO);
            Font tableHeaderFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);

            // Header banner
            PdfPTable banner = new PdfPTable(1);
            banner.setWidthPercentage(100);
            banner.setSpacingAfter(16f);
            PdfPCell bannerCell = new PdfPCell();
            bannerCell.setBackgroundColor(BRAND_NAVY);
            bannerCell.setBorder(Rectangle.NO_BORDER);
            bannerCell.setPadding(16f);
            Paragraph title = new Paragraph("PixVouch — Weekly Visual QA Report", titleFont);
            title.setSpacingAfter(4f);
            bannerCell.addElement(title);
            bannerCell.addElement(new Paragraph(
                    project.getName() + "  |  Client: " + project.getClientName()
                            + "  |  Period: " + weekStart + " to " + weekEnd,
                    subtitleFont
            ));
            banner.addCell(bannerCell);
            document.add(banner);

            // Metadata bar
            Paragraph meta = new Paragraph(
                    "Generated: " + DATE_TIME_FMT.format(Instant.now())
                            + "   •   Project ID: #" + project.getId()
                            + "   •   Project Status: " + project.getStatus(),
                    labelFont
            );
            meta.setSpacingAfter(14f);
            document.add(meta);

            // KPI Summary Row
            PdfPTable kpiTable = new PdfPTable(4);
            kpiTable.setWidthPercentage(100);
            kpiTable.setSpacingAfter(16f);
            addKpiCell(kpiTable, "REVIEWS UPLOADED", String.valueOf(metrics.totalReviews()), labelFont, kpiValueFont);
            addKpiCell(kpiTable, "AVG MATCH SCORE", metrics.averageMatchScore() + "%", labelFont, kpiValueFont);
            addKpiCell(kpiTable, "PINS (OPEN / RESOLVED)", metrics.openPins() + " / " + metrics.resolvedPins(), labelFont, kpiValueFont);
            addKpiCell(kpiTable, "FORMAL APPROVALS", String.valueOf(metrics.approvalsCount()), labelFont, kpiValueFont);
            document.add(kpiTable);

            // Executive Summary
            Paragraph summaryHeading = new Paragraph("Executive Summary", sectionFont);
            summaryHeading.setSpacingAfter(6f);
            document.add(summaryHeading);

            PdfPTable summaryBox = new PdfPTable(1);
            summaryBox.setWidthPercentage(100);
            summaryBox.setSpacingAfter(16f);
            PdfPCell summaryCell = new PdfPCell(new Phrase(summaryText, bodyFont));
            summaryCell.setBackgroundColor(SURFACE_LIGHT);
            summaryCell.setBorderColor(BORDER_LIGHT);
            summaryCell.setPadding(12f);
            summaryBox.addCell(summaryCell);
            document.add(summaryBox);

            // Screen Match-Score Progress Table
            Paragraph screensHeading = new Paragraph("Screen Version & Match-Score Progress", sectionFont);
            screensHeading.setSpacingAfter(6f);
            document.add(screensHeading);

            if (metrics.screenProgress().isEmpty()) {
                Paragraph empty = new Paragraph("No design reviews were uploaded in this reporting window.", bodyFont);
                empty.setSpacingAfter(14f);
                document.add(empty);
            } else {
                PdfPTable screenTable = new PdfPTable(new float[]{2.6f, 1.2f, 1.7f, 1.1f, 1.4f});
                screenTable.setWidthPercentage(100);
                screenTable.setSpacingAfter(16f);
                addTableHeader(screenTable, new String[]{"Screen", "Versions", "Score Progression", "Delta", "Status"}, tableHeaderFont);

                for (ScreenProgressItem item : metrics.screenProgress()) {
                    String versionRange = item.earliestVersion() == item.latestVersion()
                            ? "v" + item.latestVersion()
                            : "v" + item.earliestVersion() + " -> v" + item.latestVersion() + " (" + item.versionCount() + ")";
                    String scoreRange = item.earliestVersion() == item.latestVersion()
                            ? item.latestMatchScore() + "%"
                            : item.firstMatchScore() + "% -> " + item.latestMatchScore() + "%";
                    String deltaText = formatSignedDelta(item.scoreDelta());
                    Color deltaColor = item.scoreDelta().compareTo(BigDecimal.ZERO) > 0
                            ? POSITIVE_GREEN
                            : (item.scoreDelta().compareTo(BigDecimal.ZERO) < 0 ? NEGATIVE_RED : SLATE_MUTED);

                    addBodyCell(screenTable, item.screenName(), bodyFont);
                    addBodyCell(screenTable, versionRange, bodyFont);
                    addBodyCell(screenTable, scoreRange, bodyFont);
                    addBodyCell(screenTable, deltaText, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, deltaColor));
                    addBodyCell(screenTable, item.latestStatus().name(), bodyFont);
                }
                document.add(screenTable);
            }

            // Formal Approvals Table
            Paragraph approvalsHeading = new Paragraph("Formal Sign-Offs & Approvals", sectionFont);
            approvalsHeading.setSpacingAfter(6f);
            document.add(approvalsHeading);

            if (approvals == null || approvals.isEmpty()) {
                Paragraph none = new Paragraph("No formal screen approvals were recorded during this window.", bodyFont);
                document.add(none);
            } else {
                PdfPTable approvalsTable = new PdfPTable(new float[]{2.2f, 0.8f, 1.8f, 1.8f, 2.4f});
                approvalsTable.setWidthPercentage(100);
                addTableHeader(approvalsTable, new String[]{"Screen", "Ver", "Approved By", "Approved At", "Notes"}, tableHeaderFont);

                for (Approval approval : approvals) {
                    addBodyCell(approvalsTable, approval.getReview().getScreenName(), bodyFont);
                    addBodyCell(approvalsTable, "v" + approval.getReview().getVersionNumber(), bodyFont);
                    addBodyCell(approvalsTable, approval.getApprovedBy().getFullName(), bodyFont);
                    addBodyCell(approvalsTable, DATE_TIME_FMT.format(approval.getApprovedAt()), bodyFont);
                    addBodyCell(approvalsTable, approval.getNotes() != null ? approval.getNotes() : "—", bodyFont);
                }
                document.add(approvalsTable);
            }

            document.close();
            return baos.toByteArray();
        } catch (DocumentException | java.io.IOException ex) {
            throw new IllegalStateException("Failed to generate weekly report PDF", ex);
        }
    }

    private void addKpiCell(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(SURFACE_LIGHT);
        cell.setBorderColor(BORDER_LIGHT);
        cell.setPadding(10f);
        Paragraph pLabel = new Paragraph(label, labelFont);
        pLabel.setSpacingAfter(4f);
        Paragraph pValue = new Paragraph(value, valueFont);
        cell.addElement(pLabel);
        cell.addElement(pValue);
        table.addCell(cell);
    }

    private void addTableHeader(PdfPTable table, String[] headers, Font headerFont) {
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, headerFont));
            cell.setBackgroundColor(BRAND_INDIGO);
            cell.setBorderColor(BRAND_INDIGO);
            cell.setPadding(7f);
            cell.setHorizontalAlignment(Element.ALIGN_LEFT);
            table.addCell(cell);
        }
    }

    private void addBodyCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorderColor(BORDER_LIGHT);
        cell.setPadding(7f);
        table.addCell(cell);
    }

    private String formatSignedDelta(BigDecimal delta) {
        int cmp = delta.compareTo(BigDecimal.ZERO);
        if (cmp > 0) {
            return "+" + delta + "%";
        }
        return delta + "%";
    }
}
