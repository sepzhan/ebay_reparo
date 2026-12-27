<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="roadmap" />
</jsp:include>
<div class="resultdata">
    <h3>Reparo Remediation Roadmap</h3>
    <table class="tablesorter table table-bordered table-condensed"><thead>
    <tr valign=top><th rowspan=2>Cache</th><th colspan=4>Asset/Server Status</th></tr>
    <tr><th>Dead Server<sup>*</sup></th><th>healthState=maintenance</th></tr>
    </thead>
    <tbody>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Cassini">RR-Cassini</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        Auto-remediate Maintenance &amp; SACHECK.  Reimage and notify post breakfix.
        </td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Eval">RR-Eval</a></b></td>
        <td colspan=2>Managed by Hardware Engineering</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Eval-QA">RR-Eval-QA</a></b></td>
        <td colspan=2>Managed by Hardware Engineering</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Global-NonProd">RR-Global-NonProd</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        PaaS Enabled and hypervisor VMs dead</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Global-Prod">RR-Global-Prod</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        PaaS Enabled and hypervisor VMs dead</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Global-Secure">RR-Global-Secure</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        PaaS Enabled and hypervisor VMs dead</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Global-Sandbox">RR-Global-Sandbox</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        PaaS Enabled and hypervisor VMs dead</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Hadoop">RR-Hadoop</a></b></td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        Dependency on Hadoop Robot</td>
        <td class="alert alert-info"><i class="icon-adjust"></i> Remediate<br/>
        Dependency on Hadoop Robot</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-OpenStratus">RR-OpenStratus</a></b></td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress<br/>Baremetal reboot, persistent failure ticket to Cloudinfra (ILCM)</td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress<br/>Jira ticket (ILCM)</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-PaaSQA">RR-PaaSQA</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td></td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-GPaaSTest">RR-GPaaSTest</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td></td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-PayPal">RR-PayPal</a></b></td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress
        <br/>Onboarding PHX04 AZ. Reporting for all datacenters.</td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress
        <br/>Onboarding PHX04 AZ</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-PayPal-Cloud">RR-PayPal-Cloud</a></b></td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress
        <br/>Onboarding PHX04 AZ. Reporting for all datacenters.</td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress
        <br/>Onboarding PHX04 AZ</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Voyager">RR-Voyager</a></b></td>
        <td class="alert alert-success"><i class="icon-check"></i> Remediate</td>
        <td class="alert alert-warning"><i class="icon-wrench"></i> WorkInProgress</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Zoom">RR-Zoom</a></b></td>
        <td colspan=2>Managed by Managed Ops</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Zoom-QA">RR-Zoom-QA</a></b></td>
        <td colspan=2>Managed by Managed Ops</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=RR-Global-MP-Non-Stratus">RR-Global-MP-Non-Stratus</a></b></td>
        <td colspan=2>Managed by Managed Ops</td></tr>
    <tr valign=top><td><b><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty&reservedResource=GPIReclaim">GPIReclaim</a></b></td>
        <td colspan=2>Managed by Managed Ops</td></tr>
    </tbody></table>
    <sup>*</sup> Dead servers are servers not already in Maintenance (Faulty)
        that have been offline for more than 2 days.  Reparo sharks 
        move these servers to maintenance and remediate.<br/>
</div>
<%@include file="../apifooter.jsp"%>
