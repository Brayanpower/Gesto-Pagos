package com.proyecto.servicios.repositorys.catalogos;

import com.proyecto.servicios.entity.catalogos.CatalogoMunicipio;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogoMunicipioRepository extends JpaRepository<CatalogoMunicipio, Long> {

    List<CatalogoMunicipio> findByCatalogoEstadoId(Long estadoId);

    Optional<CatalogoMunicipio> findFirstByMunicipioIgnoreCaseAndCatalogoEstadoId(String municipio, Long estadoId);

    List<CatalogoMunicipio> findByMunicipioContainingIgnoreCaseOrderByMunicipioAsc(String municipio);
}
