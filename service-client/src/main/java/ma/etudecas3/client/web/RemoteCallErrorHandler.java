package ma.etudecas3.client.web;

import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Pas de fallback (le TP observe le comportement brut) : toute erreur
 * d'appel distant devient un 503 lisible au lieu d'une trace 500.
 */
@RestControllerAdvice
public class RemoteCallErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(RemoteCallErrorHandler.class);

    // 远程服务不可用时统一返回 503，方便在韧性测试中统计失败率
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> onRemoteError(Exception ex) {
        log.warn("Appel service-voiture en échec : {}", ex.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "status", 503,
                "error", ex.getClass().getSimpleName(),
                "message", String.valueOf(ex.getMessage()),
                "timestamp", Instant.now().toString()));
    }
}
