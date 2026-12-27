<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Production Setup</h3>
    <a name="SSL"><h3>SSL Support</h3></a>
    Reparo includes an authentication page where users are requested to enter their corp
    credentials.  This must always be run on a secure port.  Reparo includes a redirect
    of traffic from port 8080 (eBay LB insecure traffic) to 8082/https, but for this to
    be used, the service must have SSL support added.  Open a ticket for SSL on the
    application service (see: http://jirap.corp.ebay.com/browse/CEO-909).
    <br/>
    <a name="ChannelUser"><h3>Cloud Security Channel-User</h3></a>
    To utilize the CloudSecurity library (for LDAP authentication and DL lookup/expansion)
    a Channel User must be created and a secure XML key must be created and installed.
    To create an eSams channel-user, open a SECUR ticket for the reparo application
    (see: SECUR17299478).  Then work with the eSams team to get a secure XML key generated
    for that channel user.
    <p/>
    Once you have a channel user, you will need a SAML identity file.  To get this, you send
    the channel user and IPs of your service to Sam Huang.  Soon, installation of identity
    files will be a part of cmpaas and this step should not be necessary.  Once you receive
    the identify file, install it in the code at:
    resources/config/com/ebay/security/identityprovider/identities/reparo.xml
    <br/>
    In addition, the XML file must be installed on each production machine in 
    /ebay/config/identites/reparo.xml.
    Should this file not be found during service startup, the Firewall check task will 
    disable the service and instruct the user with the error: 
    LDAP identities file not found: /ebay/config/identities/reparo.xml; copy from /manifests/active/reparo/apache-tomcat/webapps/ROOT/WEB-INF/classes/config/com/ebay/security/identityprovider/identities/reparo.xml and reinstall service. 
    <br/>
    <a name="Firewall"><h3>Firewall Rules</h3></a>
    The following rules must be configured for a production instance of this service.
    <h4>ldapdmz.corp.ebay.com port 636</h4>
    Reparo needs the firewall opened on a set of machines to get to ldapdmz.corp.ebay.com 
    on port 636.  The service uses the Cloud Security helper, which tries to get 
    LDAP credentials (DLs) via the ldapdmz.corp.ebay.com.  Open a SECUR Security request
    ticket to get each instance access (see: SECUR15898232).  Note, Network Ops might
    require the owners of LDAP to provide permission.  That group mailing list is
    DL-eBay-GCT-Ops-DirectoryServices and they will want to know the SearchBase 
    (<i>OU=Accounts_User,DC=corp,DC=ebay,DC=com</i>) and LDAP filter 
    (<i>"(&amp;(objectCategory=person)(objectclass=user)(samaccountname=" + &lt;username&gt; + "))"</i>) being used.  This LDAP lookup (from LDAPPlugin) returns the groups associated with 
    a user account, which we use to determine if the user can/should have access to 
    various remediation functionality.
    <p/>
    Another ticket must be opened so that Production reparo can connect to ALL 
    Stratus Production and QA boxes on ports 22 (IPMI), 80, 443, 5000 (flask), 
    8080, 12020 (agent), LDAPS 636/TCP, IPMI 623/UDP and ICMP.  
    See ticket SECUR17480472 and SECUR22038320 for an example.
    <p/>
    Jira is the ticketing system of choice for internal groups.  The firewall ticket
    SECUR17522604 is required to get access to jirap.corp.ebay.com from production.
    <br/>
    On flexup or if a server is reimaged such that it loses it's access, open a firewall
    ticket to make the down server look like a "correct server".  See ticket SECUR21930333 
    for an example.
    </br/>
    <a name="NetworkAutomation"><h3>Network Automation Service</h3></a>
    Current production instance is a flask web app deployed using apache web server 
    and mod_WSGI on host lvs2b1c-9824.stratus.lvs.ebay.com .
      
    Follow this <a href="https://beagle.whoi.edu/redmine/projects/ibt/wiki/Deploying_Flask_Apps_with_Apache_and_Mod_WSGI">tutorial</a> to set up flask web app using apache and mod_WSGI.   
    Rules to be configured for the new host can be found in the ticket SECUR18907274. 
    For more information contact Jason Butler, Tara Sunkara.
    <p/>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
