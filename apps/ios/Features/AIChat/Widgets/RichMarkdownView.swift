import SwiftUI

/// Native SwiftUI Block-Level Markdown renderer with progressive streaming support.
/// Handles GFM tables (`| col1 | col2 |`), headings (`#`/`##`/`###`), quotes (`>`),
/// horizontal dividers (`---`), bullet/numbered lists, code blocks, and inline bold/code/links.
/// Automatically closes incomplete inline markers (`**`, `` ` ``) and holds partial tail table rows
/// during live SSE token streaming so UI never flickers or breaks layout.
public struct RichMarkdownView: View {
    private let markdown: String
    private let isStreaming: Bool

    public init(_ markdown: String, isStreaming: Bool = false) {
        self.markdown = markdown
        self.isStreaming = isStreaming
    }

    public var body: some View {
        let blocks = MarkdownBlockParser.parse(markdown, isStreaming: isStreaming)
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                renderBlock(block)
            }
        }
        .multilineTextAlignment(.leading)
        .padding(.bottom, 6)
        .fixedSize(horizontal: false, vertical: true)
    }

    @ViewBuilder
    private func renderBlock(_ block: MarkdownBlock) -> some View {
        switch block {
        case .heading(let level, let text):
            inlineText(text, isStreaming: isStreaming)
                .font(level == 1 ? AppFont.titleLg : (level == 2 ? AppFont.cardTitle : AppFont.labelLg))
                .foregroundStyle(AppColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, level <= 2 ? 4 : 2)

        case .paragraph(let text):
            inlineText(text, isStreaming: isStreaming)
                .font(AppFont.bodyMd)
                .foregroundStyle(AppColor.textPrimary)
                .lineSpacing(5)
                .fixedSize(horizontal: false, vertical: true)

        case .bulletItem(let marker, let text):
            HStack(alignment: .top, spacing: 6) {
                Text(marker)
                    .font(AppFont.bodyMd.weight(.semibold))
                    .foregroundStyle(AppColor.primary)
                    .frame(minWidth: 14, alignment: .leading)
                inlineText(text, isStreaming: isStreaming)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                    .layoutPriority(1)
            }

        case .quote(let text):
            HStack(alignment: .top, spacing: 10) {
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(AppColor.primary.opacity(0.65))
                    .frame(width: 3)
                inlineText(text, isStreaming: isStreaming)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(AppColor.bgSoft.opacity(0.75))
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

        case .divider:
            Rectangle()
                .fill(AppColor.borderSubtle)
                .frame(height: 1)
                .padding(.vertical, 2)

        case .codeBlock(let code):
            ScrollView(.horizontal, showsIndicators: false) {
                Text(code)
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundStyle(AppColor.textPrimary)
                    .padding(10)
            }
            .background(AppColor.bgSoft)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

        case .table(let headers, let rows):
            MarkdownTableView(headers: headers, rows: rows, isStreaming: isStreaming)
        }
    }

    private func inlineText(_ raw: String, isStreaming: Bool) -> Text {
        let prepared = isStreaming ? MarkdownBlockParser.autoCloseInlineSyntax(raw) : raw
        if let attr = try? AttributedString(
            markdown: prepared,
            options: AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        ) {
            return Text(attr)
        }
        return Text(prepared.replacingOccurrences(of: "**", with: ""))
    }
}

// MARK: - Native Scrollable Table Card

private struct MarkdownTableView: View {
    let headers: [String]
    let rows: [[String]]
    let isStreaming: Bool

    private var columnCount: Int {
        max(headers.count, rows.map(\.count).max() ?? 0)
    }

    var body: some View {
        let cols = max(1, columnCount)
        ScrollView(.horizontal, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                // Header row
                HStack(spacing: 0) {
                    ForEach(0..<cols, id: \.self) { c in
                        let title = c < headers.count ? headers[c] : ""
                        cellText(title, isHeader: true)
                            .frame(minWidth: cellMinWidth(for: c, totalCols: cols), maxWidth: 160, alignment: .leading)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                    }
                }
                .background(AppColor.lavenderContainer.opacity(0.55))

                // Data rows
                ForEach(Array(rows.enumerated()), id: \.offset) { rIdx, row in
                    Rectangle()
                        .fill(AppColor.borderSubtle)
                        .frame(height: 0.5)
                    HStack(spacing: 0) {
                        ForEach(0..<cols, id: \.self) { c in
                            let val = c < row.count ? row[c] : ""
                            cellText(val, isHeader: false)
                                .frame(minWidth: cellMinWidth(for: c, totalCols: cols), maxWidth: 160, alignment: .leading)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                        }
                    }
                    .background(rIdx % 2 == 1 ? AppColor.bgSoft.opacity(0.45) : Color.clear)
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 0.8)
            )
        }
    }

    private func cellMinWidth(for col: Int, totalCols: Int) -> CGFloat {
        if totalCols <= 2 { return 115 }
        if totalCols == 3 { return col == 0 ? 86 : 92 }
        return col == 0 ? 78 : 76
    }

    private func cellText(_ raw: String, isHeader: Bool) -> some View {
        let cleaned = isStreaming ? MarkdownBlockParser.autoCloseInlineSyntax(raw) : raw
        let textView: Text
        if let attr = try? AttributedString(
            markdown: cleaned,
            options: AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        ) {
            textView = Text(attr)
        } else {
            textView = Text(cleaned.replacingOccurrences(of: "**", with: ""))
        }
        return textView
            .font(isHeader ? AppFont.labelSm.weight(.semibold) : AppFont.bodySm)
            .foregroundStyle(isHeader ? AppColor.textPrimary : AppColor.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
    }
}

// MARK: - Block-Level Incremental Markdown Parser

enum MarkdownBlock: Equatable {
    case heading(level: Int, text: String)
    case paragraph(text: String)
    case bulletItem(marker: String, text: String)
    case quote(text: String)
    case divider
    case codeBlock(code: String)
    case table(headers: [String], rows: [[String]])
}

enum MarkdownBlockParser {
    static func parse(_ raw: String, isStreaming: Bool) -> [MarkdownBlock] {
        let normalized = raw.replacingOccurrences(of: "\r\n", with: "\n")
        let hasTrailingNewline = normalized.hasSuffix("\n")
        let lines = normalized.components(separatedBy: "\n")

        var blocks: [MarkdownBlock] = []
        var paragraphBuf: [String] = []
        var i = 0

        func flushParagraph() {
            if !paragraphBuf.isEmpty {
                let text = paragraphBuf.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
                if !text.isEmpty {
                    blocks.append(.paragraph(text: text))
                }
                paragraphBuf.removeAll()
            }
        }

        while i < lines.count {
            let line = lines[i]
            let trimmed = line.trimmingCharacters(in: .whitespaces)

            // Blank line -> flush paragraph
            if trimmed.isEmpty {
                flushParagraph()
                i += 1
                continue
            }

            // Fenced code block ```
            if trimmed.hasPrefix("```") {
                flushParagraph()
                i += 1
                var codeLines: [String] = []
                while i < lines.count && !lines[i].trimmingCharacters(in: .whitespaces).hasPrefix("```") {
                    codeLines.append(lines[i])
                    i += 1
                }
                if i < lines.count { i += 1 }
                blocks.append(.codeBlock(code: codeLines.joined(separator: "\n")))
                continue
            }

            // Horizontal divider --- or ***
            if isDivider(trimmed) {
                flushParagraph()
                blocks.append(.divider)
                i += 1
                continue
            }

            // GFM Table: current line has `|` AND next line is separator `|---|---|`
            if trimmed.contains("|"), i + 1 < lines.count, isTableSeparator(lines[i + 1]) {
                flushParagraph()
                let headers = splitTableRow(trimmed)
                i += 2
                var dataRows: [[String]] = []
                while i < lines.count {
                    let rowTrimmed = lines[i].trimmingCharacters(in: .whitespaces)
                    if rowTrimmed.isEmpty || !rowTrimmed.contains("|") {
                        break
                    }
                    // When streaming, hold back the very last incomplete row until it terminates with '\n'
                    let isLastLine = (i == lines.count - 1)
                    if isStreaming && isLastLine && !hasTrailingNewline {
                        break
                    }
                    dataRows.append(splitTableRow(rowTrimmed))
                    i += 1
                }
                blocks.append(.table(headers: headers, rows: dataRows))
                continue
            }

            // Heading #, ##, ###
            if let (level, headingText) = parseHeading(trimmed) {
                flushParagraph()
                blocks.append(.heading(level: level, text: headingText))
                i += 1
                continue
            }

            // Blockquote >
            if trimmed.hasPrefix(">") {
                flushParagraph()
                var quoteLines: [String] = []
                while i < lines.count {
                    let qt = lines[i].trimmingCharacters(in: .whitespaces)
                    guard qt.hasPrefix(">") else { break }
                    let stripped = qt.dropFirst().trimmingCharacters(in: .whitespaces)
                    quoteLines.append(stripped)
                    i += 1
                }
                blocks.append(.quote(text: quoteLines.joined(separator: "\n")))
                continue
            }

            // Unordered list (- , * , • )
            if trimmed.hasPrefix("- ") || trimmed.hasPrefix("* ") || trimmed.hasPrefix("• ") {
                flushParagraph()
                let content = String(trimmed.dropFirst(2)).trimmingCharacters(in: .whitespaces)
                blocks.append(.bulletItem(marker: "•", text: content))
                i += 1
                continue
            }

            // Ordered list (1. , 2. )
            if let (numMarker, content) = parseOrderedList(trimmed) {
                flushParagraph()
                blocks.append(.bulletItem(marker: numMarker, text: content))
                i += 1
                continue
            }

            // Normal text line
            paragraphBuf.append(line)
            i += 1
        }
        flushParagraph()
        return blocks
    }

    static func autoCloseInlineSyntax(_ text: String) -> String {
        var result = text
        // Auto-close unbalanced bold `**`
        let boldCount = result.components(separatedBy: "**").count - 1
        if boldCount % 2 == 1 {
            result += "**"
        }
        // Auto-close unbalanced inline code `` ` ``
        let tickCount = result.filter { $0 == "`" }.count
        if tickCount % 2 == 1 {
            result += "`"
        }
        return result
    }

    private static func isDivider(_ trimmed: String) -> Bool {
        let stripped = trimmed.replacingOccurrences(of: " ", with: "")
        guard stripped.count >= 3 else { return false }
        return stripped.allSatisfy { $0 == "-" } || stripped.allSatisfy { $0 == "*" } || stripped.allSatisfy { $0 == "_" }
    }

    private static func isTableSeparator(_ line: String) -> Bool {
        let trimmed = line.trimmingCharacters(in: .whitespaces)
        guard trimmed.contains("-") else { return false }
        let allowed = CharacterSet(charactersIn: "|-: ")
        return trimmed.unicodeScalars.allSatisfy { allowed.contains($0) } && trimmed.contains("|")
    }

    private static func splitTableRow(_ line: String) -> [String] {
        var s = line.trimmingCharacters(in: .whitespaces)
        if s.hasPrefix("|") { s = String(s.dropFirst()) }
        if s.hasSuffix("|") { s = String(s.dropLast()) }
        return s.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespaces) }
    }

    private static func parseHeading(_ trimmed: String) -> (Int, String)? {
        if trimmed.hasPrefix("### ") { return (3, String(trimmed.dropFirst(4))) }
        if trimmed.hasPrefix("## ") { return (2, String(trimmed.dropFirst(3))) }
        if trimmed.hasPrefix("# ") { return (1, String(trimmed.dropFirst(2))) }
        return nil
    }

    private static func parseOrderedList(_ trimmed: String) -> (String, String)? {
        guard let dotIdx = trimmed.firstIndex(of: "."), dotIdx > trimmed.startIndex else { return nil }
        let prefix = trimmed[..<dotIdx]
        guard prefix.count <= 2, prefix.allSatisfy(\.isNumber) else { return nil }
        let afterDot = trimmed.index(after: dotIdx)
        guard afterDot < trimmed.endIndex, trimmed[afterDot] == " " else { return nil }
        let content = String(trimmed[trimmed.index(after: afterDot)...]).trimmingCharacters(in: .whitespaces)
        return ("\(prefix).", content)
    }
}
