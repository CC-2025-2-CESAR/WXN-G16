package br.com.wxnchatbot.backend.autenticacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

import br.com.wxnchatbot.backend.model.Atendente;
import br.com.wxnchatbot.backend.repository.AtendenteRepositorio;

@WebMvcTest(AutenticacaoController.class)
@Import({ AutenticacaoConfig.class, SessaoPorCabecalhoConfig.class, AtendenteAutenticado.class })
class AutenticacaoHttpTest {

	private static final String EMAIL = "ana@wxn.example";
	private static final String SENHA = "senha-de-teste-segura";
	private static final String SESSAO = SessaoPorCabecalhoConfig.CABECALHO;
	private static final String PAINEL = "http://localhost:5173";

	@Autowired MockMvc mvc;
	@Autowired PasswordEncoder encoder;
	@MockitoBean AtendenteRepositorio atendentes;

	private Atendente conta() {
		Atendente conta = new Atendente("Ana Martins", EMAIL);
		conta.definirSenhaHash(encoder.encode(SENHA));
		when(atendentes.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(conta));
		when(atendentes.findById(conta.getId())).thenReturn(Optional.of(conta));
		return conta;
	}

	private MvcResult token() throws Exception {
		return mvc.perform(get("/api/auth/csrf"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andReturn();
	}

	private String valor(MvcResult resultado) throws Exception {
		return JsonPath.read(resultado.getResponse().getContentAsString(), "$.token");
	}

	private String sessaoDe(MvcResult resultado) {
		return resultado.getResponse().getHeader(SESSAO);
	}

	private static String credenciais(String senha) {
		return "{\"email\":\"" + EMAIL + "\",\"senha\":\"" + senha + "\"}";
	}

	@Test
	void acessoExigeLoginECsrf() throws Exception {
		// O 401 não abre sessão: senão a resposta mandaria um identificador novo ao painel.
		mvc.perform(get("/api/fila"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().doesNotExist(SESSAO))
				.andExpect(header().doesNotExist("Set-Cookie"));
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(credenciais(SENHA)))
				.andExpect(status().isForbidden());
	}

	@Test
	void loginPersisteSessaoPeloCabecalhoELogoutRevogaAcesso() throws Exception {
		Atendente conta = conta();
		MvcResult csrf = token();
		String antesDoLogin = sessaoDe(csrf);
		String valor = valor(csrf);
		assertThat(antesDoLogin).isNotBlank();
		assertThat(csrf.getResponse().getHeader("Set-Cookie")).isNull();

		MvcResult login = mvc.perform(post("/api/auth/login").header(SESSAO, antesDoLogin).header("X-XSRF-TOKEN", valor)
					.contentType(MediaType.APPLICATION_JSON).content(credenciais(SENHA)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(conta.getId().toString()))
				.andExpect(jsonPath("$.email").value(EMAIL))
				.andExpect(header().doesNotExist("Set-Cookie"))
				.andReturn();

		// O login troca o identificador (evita fixation), e o anterior deixa de valer.
		String logado = sessaoDe(login);
		assertThat(logado).isNotBlank().isNotEqualTo(antesDoLogin);
		mvc.perform(get("/api/auth/me").header(SESSAO, antesDoLogin)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());

		mvc.perform(get("/api/auth/me").header(SESSAO, logado))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nome").value("Ana Martins"))
				.andExpect(header().doesNotExist(SESSAO));
		// Logado, um pedido que muda dados continua exigindo o token CSRF.
		mvc.perform(post("/api/auth/logout").header(SESSAO, logado)).andExpect(status().isForbidden());
		mvc.perform(get("/api/auth/me").header(SESSAO, logado)).andExpect(status().isOk());

		mvc.perform(post("/api/auth/logout").header(SESSAO, logado).header("X-XSRF-TOKEN", valor))
				.andExpect(status().isNoContent())
				.andExpect(header().string(SESSAO, ""));
		// Um identificador revogado só recebe o 401: é o painel que o descarta.
		mvc.perform(get("/api/auth/me").header(SESSAO, logado))
				.andExpect(status().isUnauthorized())
				.andExpect(header().doesNotExist(SESSAO));
	}

	@Test
	void comUmaSessaoQueNaoExisteMaisOPainelConsegueOutraEEntra() throws Exception {
		conta();
		// O backend reiniciou: o painel ainda tem o identificador e o token CSRF de antes.
		MvcResult recusa = mvc.perform(post("/api/auth/login").header(SESSAO, "sessao-de-antes-do-reinicio")
					.header("X-XSRF-TOKEN", "token-de-antes")
					.contentType(MediaType.APPLICATION_JSON).content(credenciais(SENHA)))
				.andExpect(status().isForbidden())
				.andReturn();
		String nova = sessaoDe(recusa) == null ? "sessao-de-antes-do-reinicio" : sessaoDe(recusa);

		MvcResult csrf = mvc.perform(get("/api/auth/csrf").header(SESSAO, nova))
				.andExpect(status().isOk())
				.andReturn();
		String atual = sessaoDe(csrf) == null ? nova : sessaoDe(csrf);

		mvc.perform(post("/api/auth/login").header(SESSAO, atual).header("X-XSRF-TOKEN", valor(csrf))
					.contentType(MediaType.APPLICATION_JSON).content(credenciais(SENHA)))
				.andExpect(status().isOk());
	}

	@Test
	void cookieNaoAbreASessao() throws Exception {
		conta();
		MvcResult csrf = token();
		MvcResult login = mvc.perform(post("/api/auth/login").header(SESSAO, sessaoDe(csrf))
					.header("X-XSRF-TOKEN", valor(csrf))
					.contentType(MediaType.APPLICATION_JSON).content(credenciais(SENHA)))
				.andExpect(status().isOk())
				.andReturn();

		mvc.perform(get("/api/auth/me")
					.cookie(new Cookie("JSESSIONID", sessaoDe(login)), new Cookie("SESSION", sessaoDe(login))))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void painelEmOutroEnderecoPodeEnviarELerOCabecalhoDaSessao() throws Exception {
		mvc.perform(options("/api/auth/login").header("Origin", PAINEL)
					.header("Access-Control-Request-Method", "POST")
					.header("Access-Control-Request-Headers", "content-type,x-auth-token,x-xsrf-token"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", PAINEL))
				.andExpect(header().string("Access-Control-Allow-Headers", "content-type, x-auth-token, x-xsrf-token"));
		mvc.perform(get("/api/auth/csrf").header("Origin", PAINEL))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Expose-Headers", SESSAO));
		mvc.perform(get("/api/auth/csrf").header("Origin", "https://outro-site.example"))
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist(SESSAO));
	}

	@Test
	void senhaIncorretaNaoAbreSessaoAutenticada() throws Exception {
		conta();
		MvcResult csrf = token();
		String sessao = sessaoDe(csrf);
		mvc.perform(post("/api/auth/login").header(SESSAO, sessao).header("X-XSRF-TOKEN", valor(csrf))
					.contentType(MediaType.APPLICATION_JSON).content(credenciais("errada")))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/auth/me").header(SESSAO, sessao)).andExpect(status().isUnauthorized());
	}
}
