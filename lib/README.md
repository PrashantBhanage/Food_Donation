# MySQL JDBC driver

The only external JAR required to run this application is **MySQL Connector/J**.

1. Download the platform-independent ZIP archive from:
   https://dev.mysql.com/downloads/connector/j/
2. Extract it and copy the `mysql-connector-j-*.jar` file into this folder.
3. Rename the file to `mysql-connector-j.jar`.

The JAR is intentionally not committed to Git. The application source uses only Java's standard library and JDBC.