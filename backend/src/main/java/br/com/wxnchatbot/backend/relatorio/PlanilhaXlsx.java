package br.com.wxnchatbot.backend.relatorio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Celula;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Destaque;

/**
 * Monta a planilha do relatório no formato do Excel (.xlsx), sem biblioteca: um .xlsx é um zip com alguns XMLs. Abre no
 * Excel, no Google Planilhas e no LibreOffice. Os números vão como números (com formato de moeda, porcentagem ou
 * milhar), então dá para somar e fazer gráfico na própria planilha.
 */
@Component
public class PlanilhaXlsx {

	public static final String TIPO = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private static final int ESTILO_CABECALHO = 1;
	private static final int ESTILO_MOEDA = 2;
	private static final int ESTILO_PERCENTUAL = 3;
	private static final int ESTILO_QUANTIDADE = 4;
	private static final int ESTILO_TITULO = 5;
	private static final int ESTILO_SUBTITULO = 6;
	private static final int ESTILO_NEGRITO = 7;
	private static final int ESTILO_QUANTIDADE_COM_CASAS = 8;

	private static final String CONTENT_TYPES = """
			<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
			<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">\
			<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>\
			<Default Extension="xml" ContentType="application/xml"/>\
			<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>\
			<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>\
			<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>\
			</Types>""";

	private static final String RELS = """
			<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
			<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
			<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>\
			</Relationships>""";

	private static final String WORKBOOK = """
			<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
			<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" \
			xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">\
			<sheets><sheet name="Dados" sheetId="1" r:id="rId1"/></sheets></workbook>""";

	private static final String WORKBOOK_RELS = """
			<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
			<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
			<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>\
			<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>\
			</Relationships>""";

	private static final String STYLES = """
			<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
			<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">\
			<numFmts count="2"><numFmt numFmtId="164" formatCode="&quot;R$&quot;\\ #,##0.00"/>\
			<numFmt numFmtId="165" formatCode="0.00&quot;%&quot;"/></numFmts>\
			<fonts count="4"><font><sz val="11"/><name val="Calibri"/></font>\
			<font><b/><sz val="11"/><name val="Calibri"/></font>\
			<font><b/><sz val="14"/><color rgb="FF0049FF"/><name val="Calibri"/></font>\
			<font><i/><sz val="10"/><color rgb="FF5B6B7D"/><name val="Calibri"/></font></fonts>\
			<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>\
			<fill><patternFill patternType="solid"><fgColor rgb="FFDCE8FF"/><bgColor indexed="64"/></patternFill></fill></fills>\
			<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>\
			<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>\
			<cellXfs count="9"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>\
			<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>\
			<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>\
			<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>\
			<xf numFmtId="3" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>\
			<xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>\
			<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1"/>\
			<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>\
			<xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>\
			<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""";

	public byte[] gerar(ConteudoDoRelatorio conteudo) {
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(saida, StandardCharsets.UTF_8)) {
			escrever(zip, "[Content_Types].xml", CONTENT_TYPES);
			escrever(zip, "_rels/.rels", RELS);
			escrever(zip, "xl/workbook.xml", WORKBOOK);
			escrever(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS);
			escrever(zip, "xl/styles.xml", STYLES);
			escrever(zip, "xl/worksheets/sheet1.xml", planilha(conteudo));
		} catch (IOException e) {
			throw new UncheckedIOException("Não foi possível montar a planilha", e);
		}
		return saida.toByteArray();
	}

	private static void escrever(ZipOutputStream zip, String nome, String conteudo) throws IOException {
		zip.putNextEntry(new ZipEntry(nome));
		zip.write(conteudo.getBytes(StandardCharsets.UTF_8));
		zip.closeEntry();
	}

	private static String planilha(ConteudoDoRelatorio conteudo) {
		List<String> colunas = conteudo.tabela() == null ? List.of() : conteudo.tabela().colunas();
		List<List<Celula>> linhas = conteudo.tabela() == null ? List.of() : conteudo.tabela().linhas();
		StringBuilder dados = new StringBuilder();
		int linha = 1;
		dados.append(linhaDeTexto(linha++, conteudo.titulo(), ESTILO_TITULO));
		String subtitulo = (conteudo.subtitulo() == null ? "" : conteudo.subtitulo() + " · ") + "Dados de exemplo da WXN Tecnologia";
		dados.append(linhaDeTexto(linha++, subtitulo, ESTILO_SUBTITULO));
		linha++;
		int linhaDoCabecalho = linha;
		if (!colunas.isEmpty()) {
			dados.append("<row r=\"").append(linha).append("\">");
			for (int c = 0; c < colunas.size(); c++) {
				dados.append(celulaDeTexto(c, linha, colunas.get(c), ESTILO_CABECALHO));
			}
			dados.append("</row>");
			linha++;
			for (List<Celula> celulas : linhas) {
				dados.append("<row r=\"").append(linha).append("\">");
				for (int c = 0; c < celulas.size(); c++) {
					dados.append(celula(c, linha, celulas.get(c)));
				}
				dados.append("</row>");
				linha++;
			}
		}
		if (!conteudo.destaques().isEmpty()) {
			linha++;
			dados.append("<row r=\"").append(linha).append("\">").append(celulaDeTexto(0, linha, "Resumo", ESTILO_CABECALHO))
					.append(celulaDeTexto(1, linha, "", ESTILO_CABECALHO)).append("</row>");
			linha++;
			for (Destaque destaque : conteudo.destaques()) {
				dados.append("<row r=\"").append(linha).append("\">")
						.append(celulaDeTexto(0, linha, destaque.rotulo(), ESTILO_NEGRITO))
						.append(celulaDeTexto(1, linha, destaque.valor(), 0));
				if (destaque.detalhe() != null && !destaque.detalhe().isBlank()) {
					dados.append(celulaDeTexto(2, linha, destaque.detalhe(), ESTILO_SUBTITULO));
				}
				dados.append("</row>");
				linha++;
			}
		}
		StringBuilder xml = new StringBuilder("""
				<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
				<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""");
		if (!colunas.isEmpty()) {
			// Congela o cabeçalho da tabela: ao rolar, os nomes das colunas continuam aparecendo.
			xml.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"").append(linhaDoCabecalho)
					.append("\" topLeftCell=\"A").append(linhaDoCabecalho + 1)
					.append("\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>");
		}
		int quantidadeDeColunas = Math.max(3, colunas.size());
		xml.append("<cols>");
		for (int c = 0; c < quantidadeDeColunas; c++) {
			xml.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"")
					.append(c == 0 ? 30 : 22).append("\" customWidth=\"1\"/>");
		}
		xml.append("</cols><sheetData>").append(dados).append("</sheetData></worksheet>");
		return xml.toString();
	}

	private static String linhaDeTexto(int linha, String texto, int estilo) {
		return "<row r=\"" + linha + "\">" + celulaDeTexto(0, linha, texto, estilo) + "</row>";
	}

	private static String celula(int coluna, int linha, Celula celula) {
		if (celula.numero() == null || "TEXTO".equals(celula.formato())) {
			return celulaDeTexto(coluna, linha, celula.texto(), 0);
		}
		int estilo = switch (celula.formato()) {
			case "MOEDA" -> ESTILO_MOEDA;
			case "PERCENTUAL" -> ESTILO_PERCENTUAL;
			default -> FormatoBr.temCasas(celula.numero()) ? ESTILO_QUANTIDADE_COM_CASAS : ESTILO_QUANTIDADE;
		};
		return "<c r=\"" + referencia(coluna, linha) + "\" s=\"" + estilo + "\"><v>"
				+ BigDecimal.valueOf(celula.numero()).toPlainString() + "</v></c>";
	}

	private static String celulaDeTexto(int coluna, int linha, String texto, int estilo) {
		return "<c r=\"" + referencia(coluna, linha) + "\" t=\"inlineStr\"" + (estilo == 0 ? "" : " s=\"" + estilo + "\"")
				+ "><is><t xml:space=\"preserve\">" + escapar(texto) + "</t></is></c>";
	}

	private static String referencia(int coluna, int linha) {
		StringBuilder letras = new StringBuilder();
		int n = coluna + 1;
		while (n > 0) {
			int resto = (n - 1) % 26;
			letras.insert(0, (char) ('A' + resto));
			n = (n - 1) / 26;
		}
		return letras.toString() + linha;
	}

	/** Escapa o XML e tira os caracteres de controle que o XML não aceita. */
	static String escapar(String texto) {
		if (texto == null) {
			return "";
		}
		StringBuilder saida = new StringBuilder(texto.length());
		texto.codePoints().forEach(c -> {
			switch (c) {
				case '&' -> saida.append("&amp;");
				case '<' -> saida.append("&lt;");
				case '>' -> saida.append("&gt;");
				case '"' -> saida.append("&quot;");
				default -> {
					if (c == '\t' || c == '\n' || c == '\r' || c >= 0x20) {
						saida.appendCodePoint(c);
					}
				}
			}
		});
		return saida.toString();
	}
}
