package br.com.wxnchatbot.backend.autenticacao;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.config.annotation.web.http.EnableSpringHttpSession;
import org.springframework.session.web.http.HeaderHttpSessionIdResolver;
import org.springframework.session.web.http.HttpSessionIdResolver;

/**
 * A sessão do atendente vai no cabeçalho {@value #CABECALHO}, não em cookie. Em produção o painel e a API ficam em sites
 * diferentes, e o Safari (inclusive no iPhone) não manda cookie de um site para o outro: ninguém conseguia entrar.
 *
 * <p>O servidor devolve o cabeçalho quando cria a sessão ou troca o identificador (no login), devolve ele vazio quando a
 * sessão acaba, e o painel o repete em cada pedido. As sessões ficam na memória, como antes: reiniciar o backend pede
 * login de novo.
 */
@Configuration
@EnableSpringHttpSession
@EnableScheduling
public class SessaoPorCabecalhoConfig {

	public static final String CABECALHO = "X-Auth-Token";

	private final Map<String, Session> sessoes = new ConcurrentHashMap<>();

	@Bean
	MapSessionRepository sessionRepository(@Value("${server.servlet.session.timeout:30m}") Duration validade) {
		MapSessionRepository repositorio = new MapSessionRepository(sessoes);
		repositorio.setDefaultMaxInactiveInterval(validade);
		return repositorio;
	}

	@Bean
	HttpSessionIdResolver httpSessionIdResolver() {
		return HeaderHttpSessionIdResolver.xAuthToken();
	}

	/** O repositório em memória só apaga uma sessão vencida se alguém a usar; as abandonadas saem por aqui. */
	@Scheduled(fixedDelay = 15, timeUnit = TimeUnit.MINUTES)
	void descartarSessoesVencidas() {
		sessoes.values().removeIf(Session::isExpired);
	}
}
