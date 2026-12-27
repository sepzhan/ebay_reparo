#!/bin/bash
# clean /var/lib/nova/instances/
rm -f /var/lib/nova/instances/ephemeral_*_bk
rm -f /var/lib/nova/instances/_base/*_disk.local.bak

echo "All cleaned up"
