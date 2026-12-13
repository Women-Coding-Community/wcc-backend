import { Box, Button, IconButton, Paper, TextField, Typography } from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import AddIcon from '@mui/icons-material/Add';
import { ArrayPath, Control, Controller, FieldValues, Path, useFieldArray } from 'react-hook-form';

interface ResourcesSectionProps<T extends FieldValues> {
  control: Control<T>;
}

/**
 * Renders the recommended books (multiline text) and resource links (title + URL) inputs.
 * Shared by the Create and Edit mentor forms, which both store the fields as `books` and `links`.
 *
 * @param props the component props
 * @param props.control the react-hook-form control of the hosting mentor form
 * @returns the resources section
 */
export default function ResourcesSection<T extends FieldValues>({
  control,
}: ResourcesSectionProps<T>) {
  const { fields, append, remove } = useFieldArray({
    control,
    name: 'links' as ArrayPath<T>,
  });

  return (
    <Paper variant="outlined" sx={{ p: 3 }}>
      <Typography variant="h6" sx={{ mb: 2 }}>
        Resources
      </Typography>

      <Controller
        name={'books' as Path<T>}
        control={control}
        render={({ field }) => (
          <TextField
            {...field}
            fullWidth
            multiline
            rows={3}
            label="Recommend Books"
            placeholder="List recommended books..."
            sx={{ mb: 3 }}
          />
        )}
      />

      <Box
        sx={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          mb: 2,
        }}
      >
        <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>
          Links
        </Typography>
      </Box>

      {fields.map((field, index) => (
        <Box key={field.id} sx={{ display: 'flex', gap: 1, mb: 2 }}>
          <Controller
            name={`links.${index}.title` as Path<T>}
            control={control}
            render={({ field }) => (
              <TextField {...field} label="Title" placeholder="Link title" sx={{ flex: 1 }} />
            )}
          />
          <Controller
            name={`links.${index}.uri` as Path<T>}
            control={control}
            render={({ field }) => (
              <TextField {...field} label="URL" placeholder="https://..." sx={{ flex: 2 }} />
            )}
          />
          <IconButton color="error" onClick={() => remove(index)} sx={{ alignSelf: 'center' }}>
            <DeleteIcon />
          </IconButton>
        </Box>
      ))}

      <Button
        size="small"
        startIcon={<AddIcon />}
        onClick={() => append({ title: '', uri: '' } as never)}
        fullWidth
        variant="outlined"
      >
        Add Link
      </Button>
    </Paper>
  );
}
