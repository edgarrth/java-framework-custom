package pe.axiz.spring.jdbc;

import javax.sql.DataSource;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.support.ProxyDataSource;

/** Datasource-micrometer decora el pool verificado después de la inicialización del bean. */
final class ObservedJdbcSource {
  private ObservedJdbcSource() {}

  static boolean supports(DataSource source) {
    return source instanceof ProxyJdbcObject || source.getClass() == ProxyDataSource.class;
  }

  static DataSource target(DataSource source) {
    Object target =
        source instanceof ProxyJdbcObject proxy
            ? proxy.getTarget()
            : ((ProxyDataSource) source).getDataSource();
    if (!(target instanceof DataSource delegate))
      throw new IllegalStateException("JDBC observation proxy requires a DataSource target");
    return delegate;
  }
}
