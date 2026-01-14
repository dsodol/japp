Discuss: need OPtionsDlg. exposes method addTabProducer. Interested parties add themselves using this method. When open, it creates a
tab page for each producer. Need an utility method which takes a Cfg and converts it to a tree represented by CfgEditInfo extends
Map<<field name>, <field value>>. Need utility method which takes that tree and creates UI on a given composite (typically optionsdlg
tab page). Need uitlity method which maps that tree after editing back to the cfg object.