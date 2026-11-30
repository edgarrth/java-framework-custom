package pe.axiz.spring.dynamodb;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Convención de nombres de los repositorios DynamoDB.
 *
 * @param tablePrefix prefijo de tablas; vacío conserva los nombres del modelo
 */
@ConfigurationProperties("axiz.dynamodb")
public record AxizDynamoDbProperties(@DefaultValue("") String tablePrefix) {}
