package com.inningshq.creaseos.notice;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** RFC 5545 calendar writer: CRLF line ends, TEXT escaping, and folding at 75 octets. */
public final class IcsWriter {

	private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

	private IcsWriter() {
	}

	public static String calendar(String name, List<Notice> notices) {
		StringBuilder sb = new StringBuilder();
		line(sb, "BEGIN:VCALENDAR");
		line(sb, "VERSION:2.0");
		line(sb, "PRODID:-//creaseos//notices//EN");
		line(sb, "CALSCALE:GREGORIAN");
		line(sb, "METHOD:PUBLISH");
		line(sb, "X-WR-CALNAME:" + escape(name));
		for (Notice n : notices) {
			if (n.getEventStart() == null) {
				continue;
			}
			line(sb, "BEGIN:VEVENT");
			line(sb, "UID:" + n.getId() + "@creaseos");
			line(sb, "DTSTAMP:" + UTC.format(n.getUpdatedAt() == null ? Instant.now() : n.getUpdatedAt()));
			line(sb, "DTSTART:" + UTC.format(n.getEventStart()));
			line(sb, "DTEND:" + UTC.format(n.getEventEnd() != null ? n.getEventEnd() : n.getEventStart().plusSeconds(3600)));
			line(sb, "SEQUENCE:" + n.getVersion());
			line(sb, "SUMMARY:" + escape(n.getTitle()));
			line(sb, "DESCRIPTION:" + escape(n.getBody()));
			line(sb, "CATEGORIES:" + n.getCategory());
			line(sb, "END:VEVENT");
		}
		line(sb, "END:VCALENDAR");
		return sb.toString();
	}

	/** TEXT escaping; bare CR and other control characters are dropped so a notice cannot inject ICS properties. */
	static String escape(String s) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
				case '\\' -> sb.append("\\\\");
				case ';' -> sb.append("\\;");
				case ',' -> sb.append("\\,");
				case '\n' -> sb.append("\\n");
				default -> {
					if (c >= 0x20 || c == '\t') {
						sb.append(c);
					}
				}
			}
		}
		return sb.toString();
	}

	/** Folds a content line to 75 octets without splitting a UTF-8 character. */
	static void line(StringBuilder out, String content) {
		byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
		if (bytes.length <= 75) {
			out.append(content).append("\r\n");
			return;
		}
		int start = 0;
		boolean first = true;
		while (start < bytes.length) {
			int limit = first ? 75 : 74;
			int end = Math.min(bytes.length, start + limit);
			while (end < bytes.length && end > start && (bytes[end] & 0xC0) == 0x80) {
				end--;
			}
			if (!first) {
				out.append(' ');
			}
			out.append(new String(bytes, start, end - start, StandardCharsets.UTF_8)).append("\r\n");
			start = end;
			first = false;
		}
	}
}
