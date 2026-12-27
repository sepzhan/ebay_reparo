<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Source Code Highlights</h3>
    <a name="Started"><h3>Git Setup</h3></a>
    Use the following steps to checkout the code base:
    <blockquote><pre>
    mkdir reparo
    cd reparo
    git init
    git remote add origin git@github.scm.corp.ebay.com:PaaS/reparo.git
    git fetch origin
    git reset origin/master --hard
    </pre></blockquote>
    <br/>

    <a name="Ted"><h3>Ted/Eclipse Debugging</h3></a>
   	<blockquote><pre>
 	This can be accomplished by remote debugging feature in eclipse.
 	Modify startup.dev and add remote debugging parameters to JAVA_OPTS.
 	For Ex: -Xdebug -Xrunjdwp:transport=dt_socket,address=8000,server=y,suspend=n
 	In this example tomcat will listen on 8000 for remote bugging.
 	Now configure your remote debug configuration to connect to localhost on 8000 in your IDE.
 	In eclipse/ted it can be achieved by the following steps<br/>        
 	1. Open debug configurations from the run menu
 	2. Go to Remote Java Application and click on "New"
 	3. In the newly created debug configuration update the host and port information to point to the server<br/>
 	Running this debug configuration should connect you to your server. Happy Debugging!
    </pre></blockquote>
    <a name="Context"><h3>StartupListener</h3></a>
    <a href="http://gitweb.corp.ebay.com/?p=CronusJavaCommonUtil.git;a=blob_plain;f=src/main/java/com/ebay/cloud/cronus/config/StartupListener.java">src/main/java/com/ebay/cloud/cronus/StartupListener.java</a><br/>
    The StartupListener initializes the PaasContext which load the environment-specific
    configuration (dev, qa, staging or prod) and generates library-specific configuration
    files using the PropertyExpander (same format as Maven builder.)
    <br/>
    <a name="Building"><h3>How To Build</h3></a>
    To build the service you should have Maven v2.2.1 and JDK v1.6.  We build one time for all
    platforms, but for the purposes of the eBox build arguments, provide 'prod' as our
    ultimate target for all builds (we're optimistic!)<br/>
    If you don't have Maven 2 installed, install it using the following steps:
    <li>Download and install macports: http://www.macports.org/install.php</li>
    <li>Follow the macports installation steps to complete the installation.</li>
	<li>In your ~/.bash_profile file, set:</li>
	<ul> 
    <li>PATH=$PATH:$HOME/bin:/opt/local/bin:.</li>
	<li>export PATH</li></ul>
	<li>Run ". ~/.bash_profile"</li>
	<li>Run "port install maven2"</li>
	<li>Check maven2 installation by running "mvn2 &#150;version"</li>
    <p/>
    Use terminal, fetch the latest codebase from git.<br/>
    Create a folder on your local box at "/maven.repo", change the owner to yourself. <br/>
    Copy <a href="/help/settings.xml">settings.xml</a> as your maven config(usually at "~/.m2/settings.xml").<br/>
    Run "reparo/lib/install.sh" for external libraries installation.<br/>
    Use the following maven command to build the service war file 
    for <i><b>all</b></i> environments.
    (The -Dctx.environment parameter is used to indicate which environment to
    dynamically configure for during startup.)
    <blockquote><code>
    mvn2 clean install -Dcom.ebay.build.id=1 -Dcom.ebay.build.tag=LocalBuild -Dcom.ebay.build.args="-rootDirectory / -deliverable reparo -pooltype prod -calPoolName reparo -dbenv prod -train e000 -enableV3Deploy -buildid 1" -Dmaven.test.skip=true -Penv-prod
    </code></blockquote><br/>
    After the build is complete, do the following steps before running the server:<br/>
    Edit the following lines in the server.dev and server.xml files inside your apache-tomcat/conf folder. 
    Specifically change the "docBase" and "workDir" attributes to point to the correct directories on your local machine. 
    <blockquote>
    Context docBase="/Users/pritsingh/reparo/reparo/src/main/webapp"
            path="/" allowLinking="true"
            workDir="/Users/pritsingh/reparo/reparo/src/main/webapp/WEB-INF/work"
    </blockquote>
    To start the server, run apache-tomcat/bin/startup.dev<br/>
    To stop the server, run apache-tomcat/bin/shutdown.dev
    <br/>
    <a name="API"><h3>Public APIs</h3></a>
    <a href="http://gitweb.corp.ebay.com/?p=reparo.git;a=tree;f=reparo/src/main/java/com/ebay/cloud/reparo/api">src/main/java/com/ebay/cloud/reparo/api/</a>*.java<br/>
    All public APIs (exposed via Jersey/Ginger) are found in this directory.  In addition
    to the Jersey configuration, each API must include a JavaDoc spec outlining the
    parameters.  The Jersey WADL and JavaDoc are combined at build time to generate
    the human-readable help documentation.
    <br/>
    <a name="Secuirty"><h3>API Security</h3></a>
    Users may optionally secure their application service with a group of user IDs or
    a DL list.  Only administrative users
    (<%=PaasContext.getProperty("auth.admin.groups", "")%>) and those in the
    specified Administrative List of the application service may perform actions
    (i.e. restart, reboot) on the pool.  Authentication is enforced
    either through the service dashboard login or the security HTTP headers:
    <blockquote>
    X-EBAY-SOA-SECURITY-USERID<br/>
    X-EBAY-SOA-SECURITY-IAFTOKEN<br/>
    </blockquote>
    <p/>
    <br/>
    <h4>CheckHealth</h4>
    <a href="http://gitweb.corp.ebay.com/?p=reparo.git;a=blob_plain;f=reparo/src/main/java/com/ebay/cloud/reparo/api/CheckHealth.java">src/main/java/com/ebay/cloud/reparo/api/CheckHealth.java</a><br/>
    The Health check mechanism provides the status of the system health.
    At server startup, all required modules must load successfully for the
    server to mark itself as healthy.  And respond accordingly when queried.
    To view the status of Health Check of the search server,
    you can go to the main page of the Admin Console.  The server status is
    color-coded and shown as either <i>TrafficEnabled</i> or <i>TrafficDisabled</i>.
    <br/>
    <a name="StateServer"><h3>StateServer Queries</h3></a>
    <a href="http://gitweb.corp.ebay.com/?p=reparo.git;a=blob_plain;f=reparo/src/main/java/com/ebay/cloud/reparo/stateserver/StateServer.java">src/main/java/com/ebay/cloud/reparo/stateserver/StateServer.java</a><br/>
    All calls to the CMS go through this service interface.
    This layer care of logging, marshalling multiple results (in some cases) and
    wraps each API with a timer available on the Admin console for determining
    call performance.
    <br/>
    <a name="ModuleConfig"><h3>Module Configuration</h3></a>
    <a href="http://gitweb.corp.ebay.com/?p=reparo.git;a=blob_plain;f=reparo/src/main/java/com/ebay/cloud/reparo/config/Module.java">src/main/java/com/ebay/cloud/reparo/config/Module.java</a><br/>
    <br/>
    <a name="SystemConfig"><h3>System Configuration</h3></a>
    <a href="http://gitweb.corp.ebay.com/?p=reparo.git;a=blob_plain;f=reparo/src/main/java/com/ebay/cloud/reparo/config/PaasConfig.java">src/main/java/com/ebay/cloud/reparo/config/PaasConfig.java</a><br/>
    <br/>
    <a name="NewBuild"><h3>New Build</h3></a>
    For production release, please always create a new branch and make new build for 
    that branch. Branch name should follow format as "release_yyyymmdd".
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
