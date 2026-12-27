<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Service Overview</h3>
    <a name="JobLog"><h3>Job Status</h3></a>
    The Orchestration engine used for workflows also supports various job status logging.  
    This functionality will be used extensively in both the Global and Local services
    to provide detailed information as to the status of the deployment:
    <ul>
    <li> JobStatus : Log each workflow step and associated status.</li>
    <li> TaskStatus : Log the target, action and result for each node deployment</li>
    <li> AuditTrail : Provide an audit trail for all user and some internal (i.e. MMI check) actions associated with a Job</li>
    </ul>
    <br/>
    <a name="WADL"><h3>WADL/JavaDoc APIs</h3></a>
    Out of the box Jersey generates basic WADL at runtime that you can obtain from your 
    REST app via GET http://path.to.your/restapp/application.wadl. Additionally we 
    configure Jersey to create an extended WADL including e.g. additional javadoc read 
    from our resource classes using a custom doclet that writes our javadoc to a file 
    so that it can be used to extend the WADL. 
    <p/>
    The goal for the Software Deployment Service manager is to provide well documented
    RESTful APIs that return JSON responses.
    <ul>
    <li>JavaDoc/WADL combined <a href="/reparo/wadl">Human-Readable APIs</a></li>
    <li>WADL <a href="/reparo/application.wadl">XML APIs</a></li>
    </ul>
    <br/>
    <a name="Dashboard"><h3>Dashboard</h3></a>
    All APIs published by the service include an interactive test interface that shows
    the API "in action" along with the JSON request/response and full documentation for
    the call(s) being performed.  This testbed is called the  
    <a href="/dashboard/index.jsp">Dashboard</a>.
    <br/>
    <a name="Admin"><h3>Administration Console</h3></a>
    The <a href="/console/index.jsp">Administration Console</a> 
    is a password-protected web-based interface that is used
    display status, log levels, deploy indexes and code, and view
    performance, logs and peer configurations.  It's supplemental to the
    v3console/ValidateInternals (which is, of course, also available).
    Here are the main areas:
    <ul>
    <li>Home: Server starttime, memory usage and log level.</li>
    <li>Timers: Rolling timers associated with server APIs and tasks</li>
    <li>Properties: Current properties associated with the server</li>
    <li>Log: Log file viewer</li>
    </ul>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>

