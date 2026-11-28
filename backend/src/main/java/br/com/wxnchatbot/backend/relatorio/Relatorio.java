package br.com.wxnchatbot.backend.relatorio;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Um relatório enviado pela Lily, com o link público (token) que vale até {@code expiraEm}. */
@Entity
@Table(name = "relatorio")
public class Relatorio {

	@Id
	private UUID id = UUID.randomUUID();

	@Column(name = "token", nullable = false, unique = true, length = 64)
	private String token;

	@Column(name = "conversa_id", nullable = false)
	private UUID conversaId;

	@Column(name = "assunto", nullable = false, length = 40)
	private String assunto;

	@Column(name = "titulo", nullable = false, length = 200)
	private String titulo;

	@Column(name = "conteudo", nullable = false, columnDefinition = "text")
	private String conteudo;

	@Column(name = "formatos", nullable = false, length = 100)
	private String formatos;

	@Column(name = "criado_em", nullable = false)
	private Instant criadoEm;

	@Column(name = "expira_em", nullable = false)
	private Instant expiraEm;

	protected Relatorio() {
	}

	Relatorio(String token, UUID conversaId, String assunto, String titulo, String conteudoJson,
			Set<FormatoDaResposta> formatos, Instant criadoEm, Instant expiraEm) {
		this.token = Objects.requireNonNull(token, "token é obrigatório");
		this.conversaId = Objects.requireNonNull(conversaId, "conversa é obrigatória");
		this.assunto = Objects.requireNonNull(assunto, "assunto é obrigatório");
		this.titulo = titulo.length() > 200 ? titulo.substring(0, 200) : titulo;
		this.conteudo = Objects.requireNonNull(conteudoJson, "conteúdo é obrigatório");
		this.formatos = formatos.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
		this.criadoEm = criadoEm;
		this.expiraEm = expiraEm;
	}

	public UUID getId() {
		return id;
	}

	public String getToken() {
		return token;
	}

	public UUID getConversaId() {
		return conversaId;
	}

	public String getAssunto() {
		return assunto;
	}

	public String getTitulo() {
		return titulo;
	}

	String getConteudo() {
		return conteudo;
	}

	public Set<FormatoDaResposta> getFormatos() {
		Set<FormatoDaResposta> lidos = EnumSet.noneOf(FormatoDaResposta.class);
		Arrays.stream(formatos.split(",")).map(String::strip).filter(f -> !f.isEmpty()).map(FormatoDaResposta::valueOf)
				.forEach(lidos::add);
		return lidos;
	}

	public Instant getCriadoEm() {
		return criadoEm;
	}

	public Instant getExpiraEm() {
		return expiraEm;
	}

	public boolean vencido(Instant agora) {
		return !agora.isBefore(expiraEm);
	}
}
