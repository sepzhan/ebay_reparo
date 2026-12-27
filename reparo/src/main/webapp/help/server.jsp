<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Server Architecture</h3>
    <a name="System"><h3>System Design</h3></a>
    <p/>
    <i>Simplified service startup...</i><br/>
    <blockquote>
    java -Dctx.service="reparo" -Dctx.environment="qa"
    </blockquote>
    <p/>
    The service is deployed with a testbed UI that is used to debug
    jobs, APIs and analyze performance.  The testbed consists of a set of JSP pages that
    use jquery interfaces to deserialize the JSON response from the APIs and display
    as many of the capabilities of the service as possible.
    <p/>
    In addition, the testbed hosts diagnostic interfaces for inspecting jobs,
    viewing logs and performance of each API.  You can think of the testbed as a big
    interactive unit-test platform for all things software deploy.  <b><i>No feature or API
    should be exposed via the software deploy service manager that can't be investigated
    and debugged using the testbed.</i></b>
    <br/>
    The platform on which the software deploy service managers is built includes
    the following:
    <ul>
    <li> Ginger (Jersey wrapp providing REST/JSON APIs)</li>
    <li> Embedded Orchestration Engine 2.0 for Jobs and Workflows</li>
    <li> Service Manager Cronus packager (cronus-package)</li>
    <li> Ebox 4.0</li>
    <li> Cronus Agent and CMS client libraries</li>
    <li> Cronus Java utilities for shared code (i.e. PaasContext, HttpUtil)</li>
    </ul>
    <br/>
    <a name="Servers"><h3>Server Deployment</h3></a>
    The minimum deployment for a software deploy testbed consists of a single
    server and a CMS server with a topology consisting of at least one 
    application service and one service instance.
    In production, the expectation is that there will be 3 or more services
    in at least two datacenters.  The services are clustered and requires a 
    replicated mysql database in each datacenter to manage persistent workflows.
    <br/>
    <a name="Context"><h3>Startup Context</h3></a>
    The Service Managers use a "base" configuration reader that can
    read environment-specific properties at startup and generate the various static
    files required by the application (i.e. configDebug.txt configDebug-ebox.txt,
    ConfigVariableMap.properties, dsimport.txt).
    This master configuration reader is installed as a StartupListener and runs prior
    to any Module initializers. In addition, it loads in two-phases so that
    configurations in {environment}.properties only exist if they are needed to
    overload a standard configuration value. The result is a set of configuration files
    as follows:
    <blockquote><pre>
    # Default properties loaded first (90% of configurations live in this one file)

    src/main/resources/config/base.properties

    # Environment-specific overrides loaded second by PaasContext.

    src/main/resources/config/dev.properties
    src/main/resources/config/qa.properties
    src/main/resources/config/staging.properties
    src/main/resources/config/prod.properties
    </pre></blockquote>
    The result of PaasContext initializing is a global property hashmap as well
    as the generation of any static configuration files. The templates to generate are,
    of course, found in paas.properties, i.e.
    <blockquote><pre>
    config.generate = configDebug configEbox configVarmap dsimport orchengine
    config.configDebug.template = /WEB-INF/classes/config/configDebug.template
    config.configDebug.output = /WEB-INF/classes/config/configDebug.txt
    </pre></blockquote>
    <br/>
    Finally, we modified the cronus/startup script generated with the PaasWarCronus
    maven task to look for the environment in the .metadata file maintained by the
    Cronus agents and pass the environment to tomcat at startup (something like):
    <blockquote><pre>
    METADATA_FILE="$CRONUSAPP_HOME/.metadata"
    ENVIRONMENT=$(grep 'cronusType=' $METADATA_FILE | cut -d "=" -f 2)
    export JAVA_OPTS="-Dctx.environment=$ENVIRONMENT"
    ... startup tomcat
    </pre></blockquote>
    <br/>
    <a name="Health"><h3>Health Check</h3></a>
    The search servers are designed to be placed behind a load balancer.
    Each server publishes it's health as HTTP-200 <B>Traffic Enabled</B>
    or HTTP-500 <B>SERVERDOWN</B> via the HTTP request:
    <blockquote>
    http://<i>reparo-server</i>/checkHealth
    </blockquote>
    There are four occasions when the server will signal the load balancer that
    that it is unavailable (SERVERDOWN):
    <ul>
    <li> When the server comes up and fails it's self-check.  For example,
    when the server starts and is unable to initialize one of the libraries
    on which it depends or can't connect to the workflow database.</i>
    <li> When the server is in the process of starting up or shutting down.<li>
    <li> When someone has explicity marked the server offline via the admin console.</li>
    </ul>
    <br/>
    <a name="Database"><h3>MySQL Database</h3></a>
    The Embedded Orchestration Engine uses a MySQL database to persist job data
    if the IN_MEMORY_SCHEDULER is not used (dev only).  To deploy the service in a QA or
    production environment you must have a MySQL server installed and then run the
    database creation scripts in reparo/src/main/resources/scripts. Steps:
    <ul>
    <li> Create Database "quarts":  <code>CREATE DATABASE quartz;</code></li>
    <li> Add user "quartz": <code>GRANT ALL PRIVILEGES ON quartz.* TO 'quartz'@'localhost' IDENTIFIED BY 'quartz';</code></li>
    <li> Add access to "quartz": <code>GRANT ALL PRIVILEGES ON quartz.* TO 'quartz'@'%';</code></li>
    GRANT ALL PRIVILEGES ON quartz.* TO 'quartz'@'localhost' IDENTIFIED BY 'quartz';</code></li>
    <li> Create tables: <code>mysql -uquartz -pquartz -h localhost quartz < reparo/src/main/resources/scripts/quartz.sql</code></li>
    </ul>
    <br/>
    <a name="Configuration"><h3>Tomcat Configuration</h3></a>
    <h3>Encoded Slashes</h3>
    To properly support double slashes in URL arguments (necessary for Application Service,
    manifest etc.) Tomcat must be configured to allow encoded slashes:
    <blockquote><code>
    -Dorg.apache.tomcat.util.buf.UDecoder.ALLOW_ENCODED_SLASH=true
    </code></blockquote>
    <h3>Context Configuration</h3>
    <blockquote><code>
    -Dctx.environment=${ENVIRONMENT}
    </code></blockquote>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
