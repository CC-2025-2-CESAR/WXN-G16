package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Celula;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Destaque;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Tabela;

class PlanilhaXlsxTest {

	private static final ConteudoDoRelatorio CONTEUDO = new ConteudoDoRelatorio("Vendas & notas <teste>", "Junho a julho de 2026",
			"MOEDA", null, List.of(), List.of(new Destaque("Total no período", "R$ 30,00", "junho a julho")),
			new Tabela(List.of("Mês", "Vendas", "Taxa"), List.of(
					List.of(Celula.texto("Junho de 2026"), Celula.numero(10.5, "MOEDA"), Celula.numero(99.25, "PERCENTUAL")),
					List.of(Celula.texto("Julho de 2026"), Celula.numero(19.5, "MOEDA"), Celula.numero(98.0, "PERCENTUAL")))));

	@Test
	void geraUmXlsxComAsPartesQueOExcelExige() throws Exception {
		Map<String, String> partes = abrir(new PlanilhaXlsx().gerar(CONTEUDO));

		assertTrue(partes.keySet().containsAll(List.of("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
				"xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml")));
		for (String xml : partes.values()) {
			xml(xml);
		}
	}

	@Test
	void numerosVaoComoNumerosComFormatoETextoVaiEscapado() throws Exception {
		Document planilha = xml(abrir(new PlanilhaXlsx().gerar(CONTEUDO)).get("xl/worksheets/sheet1.xml"));

		Element titulo = celula(planilha, "A1");
		assertEquals("Vendas & notas <teste>", titulo.getTextContent());
		Element valor = celula(planilha, "B5");
		assertEquals("10.5", valor.getElementsByTagName("v").item(0).getTextContent());
		assertEquals("2", valor.getAttribute("s"));
		assertEquals("3", celula(planilha, "C5").getAttribute("s"));
		assertEquals("Junho de 2026", celula(planilha, "A5").getTextContent());
		assertEquals("Total no período", celula(planilha, "A9").getTextContent());
	}

	@Test
	void escapaCaracteresDeControleQueOXmlNaoAceita() {
		assertEquals("a&amp;b&lt;c&gt;d&quot;e", PlanilhaXlsx.escapar("a&b<c>d\"e\u0001"));
	}

	private static Element celula(Document planilha, String referencia) {
		NodeList celulas = planilha.getElementsByTagName("c");
		for (int i = 0; i < celulas.getLength(); i++) {
			Element celula = (Element) celulas.item(i);
			if (referencia.equals(celula.getAttribute("r"))) {
				return celula;
			}
		}
		throw new AssertionError("sem a célula " + referencia);
	}

	private static Map<String, String> abrir(byte[] xlsx) throws IOException {
		Map<String, String> partes = new HashMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
			ZipEntry entrada;
			while ((entrada = zip.getNextEntry()) != null) {
				partes.put(entrada.getName(), new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
			}
		}
		return partes;
	}

	private static Document xml(String texto) throws Exception {
		DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
		fabrica.setNamespaceAware(false);
		return fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(texto.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
	}
}
