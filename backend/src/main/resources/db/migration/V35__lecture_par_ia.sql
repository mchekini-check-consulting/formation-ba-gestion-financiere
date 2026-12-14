-- Facture lue par une intelligence artificielle (Azure OpenAI, ou Claude pour une photo ou un scan) ou par
-- la lecture habituelle. Vide : lecture en cours ou échouée, jamais lue, ou lue avant l'ajout de ce champ.
alter table facture
    add column lecture_par_ia boolean;
