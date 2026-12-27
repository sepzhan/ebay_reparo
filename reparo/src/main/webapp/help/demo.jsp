<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>

<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Demo Script</h3>
    The Reparo service is a key component of eBay's cloud platform that automates
    its infrastructure to provide seamless operation for managed services.
    We want our customers to focus on provisioning and applications, knowing
    that Reparo's mission is to hide the underlying hardware and provide 
    onboarding and remediation in support of growth, technical refresh, 
    hardware breakfix and patch management.
    <p/>
    Reparo comes from Harry Potter -- it's the mending charm that seamlessly repairs
    broken objects.  Our team have the ambitious goal to perform a bit of this magic for eBay.
    <p/>
    Now let me give you a quick tour:
    <ul>
    <li><b>Login, Reparo Home, Onboarding, Discovery and Remediation tabs</b><br/>
    <p/>
    The Reparo philosophy is, "if you can't see it working in our UI, 
    it's not working."  To visualize the cloud infrastructure, we start each
    evening indexing data from CMS.  We start with all Racks identified by owner
    stratusrack and then index all physical assets associated with these racks.
    We then index data from various application services (Raptor, V3, Cassini etc.). 
    This gives us a pretty good picture of the physical layout.
    <p/>
    Next we run servers and VMs found during our indexing through a discovery
    process where we attempt to ping each server, download OS details if they're
    running a Cronus agent and validate logins if they're ESX servers.  The resulting
    index indicates OS attributes and basic status, such as, how long a server has been offline.
    This is the only proactive monitoring we have at this time, though in the coming 
    months we hope to enhance our discovery capabilities as Puppet and SNMP metrics
    become available.
    <p/>
    After our discovery process, we analyse all assets in maintenance, all servers
    in SACHECK and all unresponsive servers.  We use a suite of analytic tools 
    to check disk, memory, LOM and configuration to determine if we can automate 
    a repair process or if we should engage the breakfix.
    <p/>
    Next we perform breakfix on the assets we have
    rules in place for.  For example, ESX servers down for more than 24 hours are flipped
    to maintenance for remediation.  Other operations teams such as Hadoop and
    OpenStratus have helped craft custom rules for their servers.
    Hadoop for example, has asked that we take action only on servers that their engine
    has put in Maintenance and SACHECK. Still others, such as Cassini
    utilize the Reparo dashboard to manually remediate their assets.
    <p/>
    Breakfix can consist of restarting VMs, rebooting and/or
    power cycling servers, and opening tickets with the ILCM team or Breakfix
    team depending on Hardware or software classification.  This diagnostic
    classification comes from a Fault report we run nightly for each asset.
    Because the fault report is only run once a day, you can sometimes see a
    lag in the status of a box via our UI until the next evening report runs.
    You can run diagnostics manually to get the current status.
    </li>
    <li><b>Faulty Assets Tab</b><br/>
    The Faulty Assets page shows all unhealthy assets and details from the nightly fault report.
    Every action Reparo performs via automation is also availble in our UI
    along with quite a few additional capabilities.  Just click
    on the yellow eye next to any asset to generate a fault report and recommended actions.
    <p/>
    Let's look at some of the diagnostics we perform.  At the basic level,
    we do SKU validation, check the Stratus metadata model, 
    and validate the LOM is accessible. If we can get on the box 
    (ESX and Cassini) we check disk usage and raid levels. We check for
    traffic via NetRanger and check the various services, VMs and VCenter
    connectivity where appropriate. 
    </li>
    <li><b>Faulty Asset Diagnostics</b><br/>
    After running diagnostics on a server, we show details of all our 
    tests.  The action shown indicates the automated action that will take place
    during the next evening breakfix session.
    The details links will show the written report that would
    flow to the ILCM or Breakfix teams should a ticket be opened.  
    The possible actions link shows the possible actions that might be appropriate
    during manual remediation.  The remainder of the report shows the collected
    fault details.  
    <p/>
    The diagnostics report can take anywhere from 1 to 4 minutes depending on the
    state of the machine, so please be patient.  As well, you'll notice that
    on each asset menu, some actions are grayed out.  These actions are deemed not
    appropriate given the state of the server.
    </li>
    <li><b>Bootstrapping Tab</b><br/>
    Let's shift gears a bit and discuss onboarding. 
    Reparo tracks and bootstraps all stratus racks.  The time
    a rack hits our datacenter and is cabled through vendor validation and
    bootstrapping is measured in hours.  
    <p/>
    What does bootstrapping do?
    <ul>
    <li>Verifies rack satisfies profile</li>
    <li>Verifies equipment works</li>
    <li>Verifies Servers not already installed</li>
    <li>Verifies default credentials set for LOMs</li>
    <li>Verifies Subnetting</li>
    <li>Verifies Cabling</li>
    <li>Ensures DHCP, DNS data obtained</li>
    <li>Updates ODB with data required</li>
    <li>Interfaces for LOMs, NICs</li>
    <li>Relationships connecting server to network</li>
    <li>Node::LOM for each ILOM</li>
    <li>FQDNs</li>
    <li>Assign fault domain</li>
    <li>Puts in global cache</li>
    </ul>
    <p/>
    Our ability to provision and remediate servers is largely due to our energies 
    during onboarding.  The rich set of metadata we collect
    and subsequent application details gathered during provisioning enables us
    provide the application-specific remediation we discussed earlier.
    </li>
    <li><b>Jobs Tab</b><br/>
    Just about all actions Reparo performs take the form of a job. The list of
    jobs is continually growing and we analyze failures each few days to see what
    additional steps we might perform to improve our success rate with tasks
    requested via automation or our operators.
    <p/>
    The Job Report shows some of our metric gathering.  We track each job, along
    with when/why it fails: whether it was a dependent system such as IAAS or DNS
    or an internal coding error, STRATUSERROR.  We also track what each of our
    operators are doing so know big brother is out there.  We have quite a bit
    of additional metrics being gathered and you can look forward to seeing activity
    logs appearing on asset, rack and application service pages showing quick summaries
    in the near future.
    <p/>
    To help understand the steps associated with Reparo actions, all our jobs are
    self-documenting.  The Job and Shark design section provides a summary of each
    step and the subsystems involved. These steps are coded in Java and involve
    a great many lines of code and logic -- we do not have the ability to let users
    custom design jobs.  But we're definitely open to suggestions for improving 
    on what we have. 
    </li>
    <li><b>UI Tricks</b><br/>
    There are a couple of UI tricks worth noting. All assets and applications
    can be pined to a private list for quick access. 
    In addition, a typeahead index of all racks, assets, servers by ip and hostname and application 
    services is available via the search box in the upper right corner.
    Lastly, we have activity filters and notifications that will be available shortly.
    </li>
    <li><b>APIs and Help</b><br/>
    Our UI also functions as our API template so every action being performed
    by the system can be scripted and called externally as a service.  Teams
    utilizing these APIs include: SEC, Search Ops, Hadoop Ops and Tools.
    If you wish to script actions against the reparo API, you will need a service
    account added to our valid operations users so we can track activity back to
    a given group.  
    In addition all the data in Reparo is available for download should you wish to get 
    lists of servers or VMs for your systems.  The Reparo design allows all calls
    to output HTML, JSON or CSV data.
    </li>
    <li><b>Health and Admin</b><br/>
    Supporting a world-class production environment requires tooling at least
    as solid as the systems being managed.  We monitor and measure all of our
    subsystems and have metrics around every API, Task and server
    component.  When Reparo signals it's unhealthy, we do not perform automation
    but typically do not restrict operator activity.  The onus is on the user
    to undestand that if Reparo is signallying that a service like CLAW is down,
    then faulty ESX migration jobs will likely fail should you kick it off 
    during an outage.
    </li>
    </ul>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
