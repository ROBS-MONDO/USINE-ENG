# USINE-ENG

Classi Java per gli impianti di produzione (mescolatore Banbury, bilancia, report).

## Nota

`java/ProdMelBanb.java` referenzia la classe `ProdMelBanbBalanceSupport`
(gestione bilancia), che al momento non fa parte di questo repository e va
aggiunta separatamente per poter compilare il progetto.

## RecipePLCMonitorService e OpcManager

- `java/SVC/OpcManager.java` (package `SVC`, V2.02): client OPC UA condiviso verso KEPServerEX.
  Chiude i client orfani, ha un backoff di 10 s tra riconnessioni fallite e fa la discovery una sola volta.
- `java/RecipePLCMonitorService.java` (package di default): servizio che confronta i valori live del PLC
  con le ricette su MIFUNE / SRV-BAMBURY. Usa `SVC.OpcManager`.
- Build testata con JDK 21 e Eclipse Milo 0.6.13.
- Il jar del servizio deve contenere **solo** `SVC.OpcManager`: una copia di `OpcManager` fuori dal package `SVC`
  (versioni vecchie) riapre connessioni senza chiuderle e satura KEPServerEX.
- `RecipePLCMonitorService.java` importa `SVC.ActiveDirectorySetup`, `SVC.DBBamburyReader` e `SVC.DBMifuneReader`,
  che non fanno parte di questo repository: vanno aggiunte, oppure gli import (non usati) rimossi, per compilare.
- Attenzione: i due file contengono credenziali in chiaro (OPC e database SQL). Conviene spostarle in un file di configurazione.
