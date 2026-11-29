package br.com.wxnchatbot.backend.relatorio;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RelatorioRepositorio extends JpaRepository<Relatorio, UUID> {

	Optional<Relatorio> findByToken(String token);
}
