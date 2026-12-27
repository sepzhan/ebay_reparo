Reparo Software TODO
--------------------

Add a weekly job to delete VMs created by Reparo (Environment) and left around -- this happens when IAAS times out on our test compute build out. 

Add option to delete AssetServer associated with an Asset in the case where the serial number
    changes.  Make available in UI any time there is no NodeServer.  Move box to probation
    and require rebootstrap.

Implement console/db DUMP/LOAD option for dump/load of SQL tables (to fixup/backup).

Implement NetworkValidate job for use upstream prior to network config

Lumos - if VIP only service, query LBMS to get servers associated with 
    VIP for opsview monitoring

Implement stackwatch lumos plugin for reflecting outages/failures from stackwatch apis.

    "title":"Control Plane Availibility",
    "url":"http://10.14.145.28/render/?target=stackwatch.phx-os-1.instance.config.boot.fail.rate&format=json&from=-1d",
    "handler":"parseCPAvailability"
 
    "title":"Data Plane Availibility",
    "url":"http://10.14.145.28/render/?target=stackwatch.phx-os-1.instance.adjusted.ping.fail.rate&format=json&from=-1d",
    "handler":"parseDPAvailability"

    "title":"Average C3 Provision Time",
    "url":"http://10.14.145.28/render/?target=stackwatch.phx-os-1.instance.config.boot.95th.sec&format=json&from=-1d",
    "handler":"parseBootTimes"
 

After cms read + 90 days. Remove Source.DEFAULT/ODB/CMS.  Remove ODB code.  
    Remove APIs that are ODB only in StateServer.  Check all if useCMS everywhere and
    remove redundant code.

SKU validation - merge facts.yaml with puppet for the latest Memory/Bios data?  This assumes
    the puppet on cassini boxes have a facts output somewhat compatible with minios facter data.

SKU Editor:
    Add an activity message when SKU editor is updated with user who updated and name of SKU.
        This will accomplish minimal logging and CMS can be used for the exact updates
        performed.
    Ability to setup a new SKU based on a facts.yaml file.  Would be an exact match.
    Per Braden:
    - (low prio) please sort list of SKUs on top-level editor page
    - (low prio) enable pre-population of create-sku page (with editable fields) from facts.yaml
    - (low prio) allow many-to-one rel for SKU::Configuration objects to HWModel objects (
    - (high prio) audit logging should allow for changes to be reverted -> capture username, old values, new values for any updates made
    - (med prio) is there a way I can get notified when changes are made to any multi-SKU objects?
 
CloudSecurityLibrary is no longer maintained by Sam Huang. It was part of the cloud
    foundation group which has also disbanded.  Should we need to rev parts of this
    library we will need to implement it in Reparo.

Build "custom" facts.sh to run via cronus agent (if available) to re-registerAsset 
    rather than PXE boot.  Possible use cases are paypal racks and healthyAsset 
    after motherboard replacement.

PCI Compliance and support of PayPal secure zone servers 
    Issues: NetDB?, Bubbles?, DNS?, DHCP?, LOMIPs are static, LOM auth?

Build OpsView editor to create/update/delete opsview elements.
    Who are our customers (SEC, ILCM, C3 Engineers, *Ops, all)
    How should we handle notifications/alerting, prolonged outages.  
    Should we capture notifications from App Service AR records or in our App.  
        Both are linkly required depending on service type
    What level of granularity should we strive for?  
        Total app healthy, APIs available, networking, dependencies (how deep)
    What about CPU/traffic etc.  Do we want responsibility for that or push 
        to have "am I healthy" URIs for each service (think IAAS)
    What is the balance between monitoring and action?  
        Should we force services that want actions to provide APIs (thing C3).  
        - My take: we won't ever have enough knowledge to fully remediate external services, lets focus on monitoring and alerting in 2014 with "instructions/help" for remediation but limited actions.
    What are the other groups providing for their own services?  One BIG goal should/could be for us to monitor and then link off to others for actions (including Reparo), like Reboot, cleanup logs etc.

Build ResourceGroup editor to create/update/delete resource groups 
    owned by new Account "ReparoOpsview".

PuppetDB integration.  Integrate with PuppetDB being built out by core services.  As part of
    discovery, pull data from PuppetDB and add to show puppet status, last checkin etc.
    Also need an easy discovery mechansim to show what servers have never checked in with puppet.
    Utilize for breakfix as well as discovery.  Awaiting Gerard to indicate PuppetDB is available.

OpenStratus KVM cleanup (per Subbu):
    Reclaim VMs.
    1. Instance failures like below. Nova thinks they are active, but VMs are
    not reachable because they did not DHCP or metadata. It is safe to
    reclaim it.
    2. Instance is in a non-NULL state, which means that, from a user point
    of view, VM is stuck in some state. If the VM is actually healthy, reset
    the state to NULL. If not, reclaim the VM.
    3. Check each hypervisor for VMs (via virsh), and see if the
    corresponding VM is active is nova. If not, clean it up.

Watch cache levels and auto-provision ESX (and nova?) servers on demand.

Implement "sol activate" when PXE boot stuck.  Need API from console 
    logging service for this (sreekanth):
    ipmi_exec "-I lanplus -U $USER -P $PW -H $HOST sol activate"
    
Once registerAsset implemented in Reparo and "primary", enable BOOTSTRAP auto-run via diagnostics and hook up on diagnostics page to autorun. 

Add puppet checkdisk (raid check) to facts.sh so we can detect hardware issues at startup/diagnostic checks.

Implement generic packager.
Application service builder.  Ability to link up existing node servers into application service (i.e. hadoop, milo etc.).


General Roadmap Items
---------------------
Sunset of Apps (disabled, how notify so can enable)
Nova Remediation
Puppet/SSH all baremetal... add nightly monitoring via puppet calls (SSH access?)
checkraid 
    1) enforce on all cassini boxes to generate hardware fault. 
    2) Integrate with facts.sh so we can find raid issues on pxe boot pre-provisioning

Move to maintenace on PING failure of EXTADMIN (disabled, requires discussion with teams)
Validate Rack Enhancements 
	Classify errors with propers codes to enable ticketing esp for networking and DNS zones and DHCP Scopes
	Provide network only validation to be done during switch config.
Network Onboarding (rework into reparo and bullet-proof)
CMS Read/Write/Sync
LOM Check/Report (enable and action)
SKU Editor
Restart of KVMs (modeled on VM Restart shark)
Auto-Remediate all resources (cassini, hadoop, open stratus etc.)
ESX Authentication/Login Sync (plan for keeping root password in sync for our use... who owns?)
Patch Management (requires Notification)
Consumer Notification:
    Messaging platform
    User subscription: RSS feeds, cassini IRC write, email/digest subscriptions, text messages etc.
    Identify associated assets for each action (i.e. apps affected by asset reboot)
    UI integration
    Ability of users to leave messages for racks/assets/servers/apps (i.e. I'm working on this...)
    Add a "default" RSS feed to reparo in Header and on pages for custom user
        (http://webdesign.about.com/od/rss/a/link_rss_feed.htm)

