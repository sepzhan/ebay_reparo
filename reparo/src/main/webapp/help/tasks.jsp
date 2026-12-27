<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Service Tasks</h3>
    <a name="JobMonitor"><h3>Job Monitor</h3></a>
    The Job monitor task task runs as a cron task 
    (<%=PaasContext.getProperty("job.JobMonitor.cron")%>).  
    This job queries for all jobs that ran in the last
    <%=PaasContext.getProperty("job.JobMonitor.maxSec")%>
    seconds and if there are 
    <%=PaasContext.getProperty("job.JobMonitor.lastnFailures")%>
    failures with no successful deployments (i.e. all Cancels or Failed jobs), 
    the job monitor sends an email alert to:
    <%=PaasContext.getProperty("job.JobMonitor.email")%>.
    <br/>
    <a name="JobCleanup"><h3>Job Cleanup</h3></a>
    The Job cleanup task task runs as a cron task 
    (<%=PaasContext.getProperty("job.JobCleanup.cron")%>).  
    This job queries for all jobs that have been running for longer than
    <%=PaasContext.getProperty("job.JobCleanup.maxSec")%>
    seconds and cancels the job.  Typically these are deploys that were paused
    and then forgotten by the user.
    <br/>
    <a name="ReportShark"><h3>Report Shark</h3></a>
    The report shark task runs nightly as a cron task 
    (<%=PaasContext.getProperty("job.JobReport.cron")%>). 
    This shark builds a job report for all jobs run in the previous 30 days and generates
    a nightly report with metrics by class of service and breaks out any failures or
    unhealthy production application services.  The nightly report is emailed to 
    (<%=PaasContext.getProperty("job.JobReport.email")%>).
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
